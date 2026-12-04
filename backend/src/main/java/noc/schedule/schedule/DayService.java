package noc.schedule.schedule;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import noc.schedule.auth.ChangeLock;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeLog;
import noc.schedule.schedule.MonthReader.Assignment;
import noc.schedule.schedule.MonthReader.Day;
import noc.schedule.web.ApiException;
import noc.schedule.web.DisplayNames;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Edição da escala feita por um admin. Nenhuma regra de jornada impede uma mudança. */
@Service
class DayService {

	private static final int MAX_NOTE_LENGTH = 80;

	private static final Set<AssignmentStatus> WORK_OR_OFF = EnumSet.of(AssignmentStatus.WORK, AssignmentStatus.OFF);

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy",
			Locale.forLanguageTag("pt-BR"));

	private final ScheduleDays days;

	private final MonthReader reader;

	private final MonthService months;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	DayService(ScheduleDays days, MonthReader reader, MonthService months, ChangeLock changeLock,
			ChangeLog changeLog) {
		this.days = days;
		this.reader = reader;
		this.months = months;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
	}

	@Transactional
	public void change(CurrentAccount current, LocalDate date, DayChange request) {
		changeLock.acquire(current);
		Day day = find(date);
		if (!Objects.equals(request.version(), day.version())) {
			throw dayChanged("Este dia mudou enquanto a tela estava aberta. Confira como ele está agora e tente de novo.");
		}
		Map<Long, AssignmentStatus> statuses = statuses(day, request.assignments());
		checkOnCall(day, request.onCallEmployeeId(), statuses);
		String note = note(request.note());

		List<Change> changes = new ArrayList<>();
		statuses.forEach((employeeId, status) -> changes.addAll(days.setStatus(employeeId, List.of(date), status)));
		changes.addAll(days.update(day, request.onCallEmployeeId(), note));
		changeLog.record(current.accountId(), ChangeAction.DAY_CHANGED, changes);
	}

	/** Muda quem trabalha em vários fins de semana e feriados. Entram todas as mudanças, ou nenhuma. */
	@Transactional
	public void changeSpecialDays(CurrentAccount current, SpecialDaysChange request) {
		changeLock.acquire(current);
		Map<LocalDate, SpecialDayChange> requested = byDate(request.days());
		Map<LocalDate, Day> existing = reader
			.days(Collections.min(requested.keySet()), Collections.max(requested.keySet()))
			.stream()
			.collect(Collectors.toMap(Day::date, Function.identity()));
		// Antes do resto: um dia que deixou de ser feriado, por exemplo, também é um dia que mudou.
		if (requested.values()
			.stream()
			.anyMatch(change -> !Objects.equals(change.version(), existing.get(change.date()).version()))) {
			throw dayChanged("A escala mudou enquanto a tela estava aberta. Confira como ela está agora e tente de novo.");
		}

		List<Change> changes = new ArrayList<>();
		requested.forEach((date, change) -> workOrOff(existing.get(date), change.assignments())
			.forEach((employeeId, status) -> changes.addAll(days.setStatus(employeeId, List.of(date), status))));
		changeLog.record(current.accountId(), ChangeAction.SPECIAL_DAYS_CHANGED, changes);
	}

	/**
	 * Muda a situação de uma pessoa entre duas datas, inclusive nos fins de semana e feriados. Férias e ausências criam
	 * em rascunho os meses que faltam.
	 */
	@Transactional
	public void changePeriod(CurrentAccount current, PeriodChange request) {
		changeLock.acquire(current);
		if (request.employeeId() == null) {
			throw ApiException.invalidField("employeeId", "Escolha a pessoa.");
		}
		if (request.status() == null) {
			throw ApiException.invalidField("status", "Escolha a situação.");
		}
		boolean createsMonths = request.status() != PeriodStatus.STANDARD;
		checkPeriod(request.firstDate(), request.lastDate(), createsMonths);
		if (createsMonths) {
			months.createUntil(current, YearMonth.from(request.lastDate()));
		}
		List<LocalDate> dates = reader.days(request.firstDate(), request.lastDate())
			.stream()
			.filter(day -> day.assignments()
				.stream()
				.anyMatch(assignment -> assignment.employeeId().equals(request.employeeId())))
			.map(Day::date)
			.toList();
		if (dates.isEmpty()) {
			throw ApiException.invalidField("employeeId", "Esta pessoa não está na escala entre as datas escolhidas.");
		}
		changeLog.record(current.accountId(), request.status().action,
				days.setStatus(request.employeeId(), dates, request.status().assignment));
	}

	private Map<LocalDate, SpecialDayChange> byDate(List<SpecialDayChange> requested) {
		Map<LocalDate, SpecialDayChange> byDate = new TreeMap<>();
		for (SpecialDayChange change : requested == null ? List.<SpecialDayChange>of() : requested) {
			if (change == null || change.date() == null || byDate.put(change.date(), change) != null) {
				throw ApiException.invalidField("days", "Informe cada dia uma vez, com a data.");
			}
		}
		if (byDate.isEmpty()) {
			throw ApiException.invalidField("days", "Informe os dias que mudam.");
		}
		if (!isCreated(Collections.min(byDate.keySet())) || !isCreated(Collections.max(byDate.keySet()))) {
			throw ApiException.invalidField("days", "Escolha dias de meses já criados.");
		}
		return byDate;
	}

	/** As mudanças de um dia, se ele e as pessoas puderem mudar em lote. */
	private static Map<Long, AssignmentStatus> workOrOff(Day day, List<Assignment> requested) {
		if (day.holiday() == null && !ScheduleDays.isWeekend(day.date())) {
			throw ApiException.invalidField("days", "Escolha só fins de semana e feriados.");
		}
		Set<Long> changeable = day.assignments()
			.stream()
			.filter(assignment -> WORK_OR_OFF.contains(assignment.status()))
			.map(Assignment::employeeId)
			.collect(Collectors.toSet());
		Map<Long, AssignmentStatus> statuses = new HashMap<>();
		for (Assignment assignment : requested == null ? List.<Assignment>of() : requested) {
			// Quem sai do conjunto não pode aparecer de novo.
			if (assignment == null || assignment.status() == null || !WORK_OR_OFF.contains(assignment.status())
					|| !changeable.remove(assignment.employeeId())) {
				throw ApiException.invalidField("days",
						"Informe trabalho ou folga, uma vez para cada pessoa que não está de férias nem ausente.");
			}
			statuses.put(assignment.employeeId(), assignment.status());
		}
		return statuses;
	}

	private static ApiException dayChanged(String message) {
		return new ApiException(HttpStatus.CONFLICT, "DAY_CHANGED", message);
	}

	/** A data vem do endereço e pode ser qualquer uma, até as que o banco não aceita. */
	private Day find(LocalDate date) {
		if (!isCreated(date)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Dia não encontrado.");
		}
		return reader.days(date, date).getFirst();
	}

	private boolean isCreated(LocalDate date) {
		return days.firstDay().filter(first -> !date.isBefore(first)).isPresent()
				&& days.lastDay().filter(last -> !date.isAfter(last)).isPresent();
	}

	private static Map<Long, AssignmentStatus> statuses(Day day, List<Assignment> requested) {
		List<Long> team = day.assignments().stream().map(Assignment::employeeId).sorted().toList();
		if (requested == null || requested.stream()
			.anyMatch(assignment -> assignment == null || assignment.employeeId() == null || assignment.status() == null)
				|| !requested.stream().map(Assignment::employeeId).sorted().toList().equals(team)) {
			throw ApiException.invalidField("assignments", "Informe a situação de cada pessoa da equipe no dia.");
		}
		return requested.stream().collect(Collectors.toMap(Assignment::employeeId, Assignment::status));
	}

	private static void checkOnCall(Day day, Long employeeId, Map<Long, AssignmentStatus> statuses) {
		if (employeeId != null && !employeeId.equals(day.onCallEmployeeId()) && !statuses.containsKey(employeeId)) {
			throw ApiException.invalidField("onCallEmployeeId", "Escolha alguém que faça parte da equipe no dia.");
		}
	}

	private static String note(String raw) {
		String note = DisplayNames.normalize(raw);
		if (note.length() > MAX_NOTE_LENGTH) {
			throw ApiException.invalidField("note", "Use até " + MAX_NOTE_LENGTH + " caracteres.");
		}
		if (DisplayNames.hasInvisible(note)) {
			throw ApiException.invalidField("note", "A observação tem caracteres que não podem ser usados.");
		}
		return note.isEmpty() ? null : note;
	}

	private void checkPeriod(LocalDate first, LocalDate last, boolean createsMonths) {
		if (first == null) {
			throw ApiException.invalidField("firstDate", "Informe a data.");
		}
		if (last == null) {
			throw ApiException.invalidField("lastDate", "Informe a data.");
		}
		if (last.isBefore(first)) {
			throw ApiException.invalidField("lastDate", "A data final vem antes da inicial.");
		}
		LocalDate min = days.firstDay()
			.orElseThrow(() -> ApiException.invalidField("firstDate", "Crie um mês antes."));
		LocalDate max = createsMonths ? months.lastCreatableDay() : days.lastDay().orElseThrow();
		for (Map.Entry<String, LocalDate> date : List.of(Map.entry("firstDate", first), Map.entry("lastDate", last))) {
			if (date.getValue().isBefore(min) || date.getValue().isAfter(max)) {
				throw ApiException.invalidField(date.getKey(),
						"Escolha uma data entre " + DAY.format(min) + " e " + DAY.format(max) + ".");
			}
		}
	}

	/**
	 * @param version a que veio na consulta do dia
	 * @param assignments todos que fazem parte da equipe no dia
	 * @param onCallEmployeeId nulo para deixar o dia sem ninguém
	 * @param note vazia para remover
	 */
	record DayChange(Integer version, List<Assignment> assignments, Long onCallEmployeeId, String note) {
	}

	/** @param days só os que mudam, de qualquer mês já criado */
	record SpecialDaysChange(List<SpecialDayChange> days) {
	}

	/**
	 * @param version a que veio na consulta do dia
	 * @param assignments só de quem muda, com trabalho ou folga
	 */
	record SpecialDayChange(LocalDate date, Integer version, List<Assignment> assignments) {
	}

	record PeriodChange(Long employeeId, PeriodStatus status, LocalDate firstDate, LocalDate lastDate) {
	}

	enum PeriodStatus {

		VACATION(AssignmentStatus.VACATION, ChangeAction.VACATION_ADDED),

		ABSENCE(AssignmentStatus.ABSENCE, ChangeAction.ABSENCE_ADDED),

		/** Trabalho de segunda a sexta, e folga nos fins de semana e feriados. */
		STANDARD(null, ChangeAction.STANDARD_RESTORED);

		private final AssignmentStatus assignment;

		private final ChangeAction action;

		PeriodStatus(AssignmentStatus assignment, ChangeAction action) {
			this.assignment = assignment;
			this.action = action;
		}

	}

}
