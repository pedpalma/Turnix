package noc.schedule.schedule;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy",
			Locale.forLanguageTag("pt-BR"));

	private final ScheduleDays days;

	private final MonthReader reader;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	DayService(ScheduleDays days, MonthReader reader, ChangeLock changeLock, ChangeLog changeLog) {
		this.days = days;
		this.reader = reader;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
	}

	@Transactional
	public void change(CurrentAccount current, LocalDate date, DayChange request) {
		changeLock.acquire(current);
		Day day = find(date);
		if (!Objects.equals(request.version(), day.version())) {
			throw new ApiException(HttpStatus.CONFLICT, "DAY_CHANGED",
					"Este dia mudou enquanto a tela estava aberta. Confira como ele está agora e tente de novo.");
		}
		Map<Long, AssignmentStatus> statuses = statuses(day, request.assignments());
		checkOnCall(day, request.onCallEmployeeId(), statuses);
		String note = note(request.note());

		List<Change> changes = new ArrayList<>();
		statuses.forEach((employeeId, status) -> changes.addAll(days.setStatus(employeeId, List.of(date), status)));
		changes.addAll(days.update(day, request.onCallEmployeeId(), note));
		changeLog.record(current.accountId(), ChangeAction.DAY_CHANGED, changes);
	}

	/** Muda a situação de uma pessoa entre duas datas, inclusive nos fins de semana e feriados. */
	@Transactional
	public void changePeriod(CurrentAccount current, PeriodChange request) {
		changeLock.acquire(current);
		if (request.employeeId() == null) {
			throw ApiException.invalidField("employeeId", "Escolha a pessoa.");
		}
		if (request.status() == null) {
			throw ApiException.invalidField("status", "Escolha a situação.");
		}
		checkPeriod(request.firstDate(), request.lastDate());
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

	private void checkPeriod(LocalDate first, LocalDate last) {
		if (first == null) {
			throw ApiException.invalidField("firstDate", "Informe a data.");
		}
		if (last == null) {
			throw ApiException.invalidField("lastDate", "Informe a data.");
		}
		if (last.isBefore(first)) {
			throw ApiException.invalidField("lastDate", "A data final vem antes da inicial.");
		}
		for (Map.Entry<String, LocalDate> date : List.of(Map.entry("firstDate", first), Map.entry("lastDate", last))) {
			if (!isCreated(date.getValue())) {
				throw ApiException.invalidField(date.getKey(), days.lastDay()
					.map(lastDay -> "Escolha uma data entre " + DAY.format(days.firstDay().orElseThrow()) + " e "
							+ DAY.format(lastDay) + ".")
					.orElse("Crie um mês antes."));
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
