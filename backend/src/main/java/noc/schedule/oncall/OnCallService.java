package noc.schedule.oncall;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import noc.schedule.account.AccountRepository;
import noc.schedule.account.Employee;
import noc.schedule.auth.ChangeLock;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeLog;
import noc.schedule.schedule.ScheduleDays;
import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Ordem do plantão: uma semana por pessoa, de segunda a domingo. Mudanças valem a partir da próxima segunda. */
@Service
public class OnCallService {

	private final OnCallTurnRepository turns;

	private final AccountRepository accounts;

	private final ScheduleDays scheduleDays;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	private final Clock clock;

	OnCallService(OnCallTurnRepository turns, AccountRepository accounts, ScheduleDays scheduleDays,
			ChangeLock changeLock, ChangeLog changeLog, Clock clock) {
		this.turns = turns;
		this.accounts = accounts;
		this.scheduleDays = scheduleDays;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public RotationResponse rotation() {
		return describe(upcoming());
	}

	/**
	 * @param seenEmployeeIds a ordem que estava na tela. Se não for mais a atual, porque outro admin a mudou ou a
	 * semana virou, a nova daria semanas a quem não deveria
	 * @param employeeIds a ordem completa, a começar por quem fica na próxima semana
	 */
	@Transactional
	public RotationResponse change(CurrentAccount current, List<Long> seenEmployeeIds, List<Long> employeeIds) {
		changeLock.acquire(current);
		if (employeeIds == null || employeeIds.isEmpty()) {
			throw ApiException.invalidField("employeeIds", "Deixe pelo menos uma pessoa no plantão.");
		}
		if (new HashSet<>(employeeIds).size() < employeeIds.size()) {
			throw ApiException.invalidField("employeeIds", "Cada pessoa entra uma vez só na ordem do plantão.");
		}
		if (!ids(upcoming().stream().map(Week::employee).toList()).equals(seenEmployeeIds)) {
			throw new ApiException(HttpStatus.CONFLICT, "ROTATION_CHANGED",
					"A ordem do plantão mudou enquanto a tela estava aberta. Confira e tente de novo.");
		}
		Map<Long, Employee> team = accounts.findActiveEmployees()
			.stream()
			.collect(Collectors.toMap(Employee::getId, Function.identity()));
		if (!team.keySet().containsAll(employeeIds)) {
			throw new ApiException(HttpStatus.CONFLICT, "NOT_ON_TEAM",
					"Alguém desta ordem não faz mais parte da equipe. Confira a lista e tente de novo.");
		}
		changeLog.record(current.accountId(), ChangeAction.ROTATION_CHANGED,
				replace(seenEmployeeIds, employeeIds.stream().map(team::get).toList()));
		return rotation();
	}

	/**
	 * Tira da ordem quem sai da equipe. Os demais seguem na mesma sequência.
	 *
	 * @return o que mudou, para o histórico
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public List<Change> remove(Employee employee) {
		List<Employee> order = new ArrayList<>(upcoming().stream().map(Week::employee).toList());
		List<Long> oldOrder = ids(order);
		if (!order.removeIf(other -> other.getId().equals(employee.getId()))) {
			return List.of();
		}
		if (order.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "LAST_ON_CALL",
					"Esta é a única pessoa no plantão. Inclua outra antes.");
		}
		return replace(oldOrder, order);
	}

	/**
	 * Quem fica na semana que começa na segunda-feira informada, pela ordem atual. Antes da última mudança, é a mesma
	 * sequência contada para trás.
	 *
	 * @return o funcionário, ou nulo se não há ninguém no plantão
	 */
	@Transactional(readOnly = true)
	public Long employeeInWeek(LocalDate monday) {
		List<OnCallTurn> all = turns.findAllWithEmployee();
		return all.stream()
			.filter(turn -> turn.nextWeekFrom(monday, all.size()).equals(monday))
			.map(turn -> turn.getEmployee().getId())
			.findFirst()
			.orElse(null);
	}

	private List<Week> upcoming() {
		List<OnCallTurn> all = turns.findAllWithEmployee();
		LocalDate monday = nextMonday();
		return all.stream()
			.map(turn -> new Week(turn.getEmployee(), turn.nextWeekFrom(monday, all.size())))
			.sorted(Comparator.comparing(Week::monday))
			.toList();
	}

	private List<Change> replace(List<Long> oldOrder, List<Employee> order) {
		turns.clear();
		LocalDate monday = nextMonday();
		List<OnCallTurn> newTurns = new ArrayList<>();
		for (Employee employee : order) {
			newTurns.add(new OnCallTurn(employee, monday.plusWeeks(newTurns.size())));
		}
		turns.saveAll(newTurns);
		List<Change> changes = new ArrayList<>();
		changes.add(Change.rotation(oldOrder, ids(order)));
		scheduleDays.lastDay().ifPresent(lastDay -> changes.addAll(updateSchedule(order, monday, lastDay)));
		return changes;
	}

	private static List<Long> ids(List<Employee> order) {
		return order.stream().map(Employee::getId).toList();
	}

	private List<Change> updateSchedule(List<Employee> order, LocalDate firstMonday, LocalDate lastDay) {
		List<Change> changes = new ArrayList<>();
		int week = 0;
		for (LocalDate monday = firstMonday; !monday.isAfter(lastDay); monday = monday.plusWeeks(1)) {
			changes.addAll(
					scheduleDays.putOnCall(order.get(week % order.size()).getId(), monday, monday.plusDays(6)));
			week++;
		}
		return changes;
	}

	private RotationResponse describe(List<Week> weeks) {
		List<Long> included = weeks.stream().map(week -> week.employee().getId()).toList();
		return new RotationResponse(nextMonday(),
				weeks.stream()
					.map(week -> new Turn(week.employee().getId(), week.employee().getName(), week.monday()))
					.toList(),
				accounts.findActiveEmployees()
					.stream()
					.filter(employee -> !included.contains(employee.getId()))
					.map(employee -> new Person(employee.getId(), employee.getName()))
					.toList());
	}

	/** Na segunda-feira, a semana já começou, e a próxima é a seguinte. */
	private LocalDate nextMonday() {
		return LocalDate.now(clock).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
	}

	private record Week(Employee employee, LocalDate monday) {
	}

	/**
	 * @param changesFrom segunda-feira em que uma mudança feita agora passa a valer
	 * @param turns a começar por quem fica na próxima semana
	 * @param available quem é da equipe e não está no plantão
	 */
	record RotationResponse(LocalDate changesFrom, List<Turn> turns, List<Person> available) {
	}

	record Turn(Long employeeId, String name, LocalDate nextWeek) {
	}

	record Person(Long employeeId, String name) {
	}

}
