package noc.schedule.schedule;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import noc.schedule.account.Role;
import noc.schedule.auth.ChangeLock;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeField;
import noc.schedule.changelog.ChangeLog;
import noc.schedule.notification.NotificationType;
import noc.schedule.notification.Notifier;
import noc.schedule.oncall.OnCallService;
import noc.schedule.schedule.MonthReader.Day;
import noc.schedule.schedule.MonthReader.Person;
import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Meses da escala, criados e publicados em ordem. */
@Service
class MonthService {

	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("MMMM 'de' yyyy",
			Locale.forLanguageTag("pt-BR"));

	private final ScheduleMonthRepository months;

	private final ScheduleDays days;

	private final MonthReader reader;

	private final OnCallService onCall;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	private final Notifier notifier;

	private final Clock clock;

	MonthService(ScheduleMonthRepository months, ScheduleDays days, MonthReader reader, OnCallService onCall,
			ChangeLock changeLock, ChangeLog changeLog, Notifier notifier, Clock clock) {
		this.months = months;
		this.days = days;
		this.reader = reader;
		this.onCall = onCall;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
		this.notifier = notifier;
		this.clock = clock;
	}

	/** Para um funcionário, é como se os rascunhos não existissem. */
	@Transactional(readOnly = true)
	public MonthsResponse list(CurrentAccount current) {
		List<ScheduleMonth> all = months.findAllByOrderByFirstDay();
		if (current.role().seesEverything()) {
			return new MonthsResponse(all.stream().map(MonthResponse::of).toList(),
					current.role() == Role.ADMIN ? creatable(all) : List.of());
		}
		return new MonthsResponse(all.stream()
			.filter(month -> month.getStatus() == MonthStatus.PUBLISHED)
			.map(MonthResponse::of)
			.toList(), List.of());
	}

	/** Para um funcionário, um rascunho responde como um mês que não existe. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public MonthDetailsResponse find(CurrentAccount current, YearMonth requested) {
		ScheduleMonth month = visible(current, requested);
		return new MonthDetailsResponse(requested, month.getStatus(), reader.people(requested),
				reader.days(requested));
	}

	/** O mês, se a conta pode vê-lo. */
	private ScheduleMonth visible(CurrentAccount current, YearMonth requested) {
		ScheduleMonth month = find(months.findAllByOrderByFirstDay(), requested);
		if (month.getStatus() == MonthStatus.DRAFT && !current.role().seesEverything()) {
			throw notFound();
		}
		return month;
	}

	/** A contagem segue as mesmas regras de acesso da consulta do mês. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public CountResponse count(CurrentAccount current, YearMonth requested) {
		visible(current, requested);
		return new CountResponse(requested, MonthCount.count(requested, reader.people(requested),
				reader.days(MonthCount.firstDay(requested), requested.atEndOfMonth())));
	}

	/** A planilha segue as mesmas regras de acesso da consulta do mês. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Spreadsheet spreadsheet(CurrentAccount current, YearMonth requested) {
		MonthDetailsResponse month = find(current, requested);
		Set<Long> employeeIds = new HashSet<>();
		month.people().forEach(person -> employeeIds.add(person.employeeId()));
		month.days()
			.stream()
			.map(Day::onCallEmployeeId)
			.filter(Objects::nonNull)
			.forEach(employeeIds::add);
		return new Spreadsheet("escala-" + requested + ".xlsx",
				MonthSpreadsheet.write(month, reader.names(employeeIds)));
	}

	@Transactional
	public MonthResponse create(CurrentAccount current, YearMonth month) {
		changeLock.acquire(current);
		if (month == null) {
			throw ApiException.invalidField("month", "Escolha o mês.");
		}
		if (!creatable(months.findAllByOrderByFirstDay()).contains(month)) {
			throw new ApiException(HttpStatus.CONFLICT, "MONTH_OUT_OF_ORDER",
					"Os meses são criados em ordem. Confira a lista e tente de novo.");
		}
		return MonthResponse.of(createDraft(current, month));
	}

	/**
	 * Cria em rascunho os meses que faltam até o informado. Quem chama precisa ter a trava das mudanças, e já haver um
	 * mês.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void createUntil(CurrentAccount current, YearMonth last) {
		YearMonth next = months.findAllByOrderByFirstDay().getLast().getMonth().plusMonths(1);
		for (; !next.isAfter(last); next = next.plusMonths(1)) {
			createDraft(current, next);
		}
	}

	/** Último dia que pode ser criado: o fim do próximo ano. */
	LocalDate lastCreatableDay() {
		return LocalDate.of(Year.now(clock).getValue() + 1, Month.DECEMBER, 31);
	}

	private ScheduleMonth createDraft(CurrentAccount current, YearMonth month) {
		ScheduleMonth created = months.save(new ScheduleMonth(month));
		days.create(month.atDay(1), month.atEndOfMonth());
		fillOnCall(month);
		recordStatus(current, ChangeAction.MONTH_CREATED, month, null, MonthStatus.DRAFT);
		return created;
	}

	@Transactional
	public MonthResponse publish(CurrentAccount current, YearMonth requested) {
		changeLock.acquire(current);
		List<ScheduleMonth> all = months.findAllByOrderByFirstDay();
		ScheduleMonth month = find(all, requested);
		if (month.getStatus() == MonthStatus.PUBLISHED) {
			return MonthResponse.of(month);
		}
		ScheduleMonth next = all.stream()
			.filter(candidate -> candidate.getStatus() == MonthStatus.DRAFT)
			.findFirst()
			.orElseThrow();
		if (next != month) {
			throw new ApiException(HttpStatus.CONFLICT, "MONTH_OUT_OF_ORDER",
					"Publique " + NAME.format(next.getMonth()) + " antes.");
		}
		month.publish(clock.instant());
		// O histórico consulta no banco quais meses a equipe já vê, e este é um deles.
		months.flush();
		recordStatus(current, ChangeAction.MONTH_PUBLISHED, requested, MonthStatus.DRAFT, MonthStatus.PUBLISHED);
		notifier.toEveryone(current.accountId(), NotificationType.MONTH_PUBLISHED,
				"A escala de " + NAME.format(requested) + " foi publicada.", "/schedule?month=" + requested);
		return MonthResponse.of(month);
	}

	private void recordStatus(CurrentAccount current, ChangeAction action, YearMonth month, MonthStatus from,
			MonthStatus to) {
		changeLog.record(current.accountId(), action, List.of(
				Change.onDate(month.atDay(1), ChangeField.MONTH, from == null ? null : from.name(), to.name())));
	}

	private static ScheduleMonth find(List<ScheduleMonth> all, YearMonth requested) {
		return all.stream()
			.filter(candidate -> candidate.getMonth().equals(requested))
			.findFirst()
			.orElseThrow(MonthService::notFound);
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Mês não encontrado.");
	}

	/** O primeiro pode ser o mês atual ou o próximo. Depois, só o seguinte ao último, até o fim do próximo ano. */
	private List<YearMonth> creatable(List<ScheduleMonth> existing) {
		YearMonth current = YearMonth.now(clock);
		if (existing.isEmpty()) {
			return List.of(current, current.plusMonths(1));
		}
		YearMonth next = existing.getLast().getMonth().plusMonths(1);
		return next.atDay(1).isAfter(lastCreatableDay()) ? List.of() : List.of(next);
	}

	private void fillOnCall(YearMonth month) {
		LocalDate monday = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		for (; !monday.isAfter(month.atEndOfMonth()); monday = monday.plusWeeks(1)) {
			Long employeeId = onCall.employeeInWeek(monday);
			if (monday.isBefore(month.atDay(1))) {
				// A semana continua como a ordem a deixou no mês anterior, mesmo sem ninguém: ela pode ter mudado depois.
				Optional<Optional<Long>> eve = days.rotationAt(month.atDay(1).minusDays(1));
				if (eve.isPresent()) {
					employeeId = eve.get().orElse(null);
				}
			}
			LocalDate first = monday.isBefore(month.atDay(1)) ? month.atDay(1) : monday;
			LocalDate sunday = monday.plusDays(6);
			days.putOnCall(employeeId, first, sunday.isAfter(month.atEndOfMonth()) ? month.atEndOfMonth() : sunday);
		}
	}

	/** @param creatable meses que um admin pode criar agora; vazio para funcionário */
	record MonthsResponse(List<MonthResponse> months, List<YearMonth> creatable) {
	}

	/**
	 * @param people quem aparece na escala do mês, em ordem alfabética
	 * @param days todos os dias do mês, em ordem
	 */
	record MonthDetailsResponse(YearMonth month, MonthStatus status, List<Person> people, List<Day> days) {
	}

	record Spreadsheet(String fileName, byte[] content) {
	}

	/** @param people quem aparece na escala do mês, em ordem alfabética */
	record CountResponse(YearMonth month, List<MonthCount.PersonCount> people) {
	}

	record MonthResponse(YearMonth month, MonthStatus status) {

		static MonthResponse of(ScheduleMonth month) {
			return new MonthResponse(month.getMonth(), month.getStatus());
		}

	}

}
