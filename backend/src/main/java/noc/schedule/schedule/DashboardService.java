package noc.schedule.schedule;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.holiday.HolidayCalendar;
import noc.schedule.schedule.MonthReader.Assignment;
import noc.schedule.schedule.MonthReader.Day;
import noc.schedule.schedule.MonthReader.Person;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** O que a tela inicial mostra, a partir de hoje. Cada papel vê só o que pode ver da escala. */
@Service
class DashboardService {

	private static final int WEEK = 7;

	private static final int HOLIDAYS = 3;

	private final JdbcClient jdbc;

	private final MonthReader reader;

	private final ScheduleDays days;

	private final HolidayCalendar holidays;

	private final Clock clock;

	DashboardService(JdbcClient jdbc, MonthReader reader, ScheduleDays days, HolidayCalendar holidays, Clock clock) {
		this.jdbc = jdbc;
		this.reader = reader;
		this.days = days;
		this.holidays = holidays;
		this.clock = clock;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public DashboardResponse show(CurrentAccount current) {
		LocalDate today = LocalDate.now(clock);
		// O RH vê o mesmo que o admin.
		boolean everything = current.role().seesEverything();
		Optional<LocalDate> lastPublished = lastPublishedDay();
		LocalDate last = (everything ? days.lastDay() : lastPublished).filter(day -> !day.isBefore(today))
			.orElse(today.minusDays(1));
		List<Day> ahead = last.isBefore(today) ? List.of() : reader.days(today, last);
		Map<LocalDate, Day> byDate = ahead.stream().collect(Collectors.toMap(Day::date, Function.identity()));
		Long own = current.employeeId();

		List<UpcomingHoliday> upcoming = holidays
			.between(today, LocalDate.of(today.getYear() + 1, Month.DECEMBER, 31))
			.entrySet()
			.stream()
			.limit(HOLIDAYS)
			.map(holiday -> new UpcomingHoliday(holiday.getKey(), holiday.getValue(), byDate.get(holiday.getKey())))
			.toList();
		List<Day> published = ahead.stream()
			.filter(day -> lastPublished.filter(lastDay -> !day.date().isAfter(lastDay)).isPresent())
			.toList();
		// A semana de hoje é julgada inteira. Os meses são publicados em ordem, então os dias dela que já passaram
		// também estão publicados.
		List<Day> publishedWeeks = !everything || published.isEmpty() ? List.of()
				: reader.days(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
						published.getLast().date());
		List<Person> people = last.isBefore(today) ? List.of() : reader.people(today, last);
		return new DashboardResponse(today, people,
				ahead.stream().filter(day -> day.date().isBefore(today.plusDays(WEEK))).toList(),
				onCallNow(ahead, today), nextSpecial(ahead, everything ? null : own),
				own == null ? null : nextOff(ahead, own),
				own == null ? null
						: ahead.stream()
							.filter(day -> own.equals(day.onCallEmployeeId()))
							.map(Day::date)
							.findFirst()
							.orElse(null),
				upcoming, everything ? warnings(today, people, published, publishedWeeks) : List.of());
	}

	private Optional<LocalDate> lastPublishedDay() {
		return jdbc
			.sql("select (max(first_day) + interval '1 month' - interval '1 day')::date from schedule_month "
					+ "where status = 'PUBLISHED'")
			.query(LocalDate.class)
			.optional();
	}

	/** Quem está de plantão hoje e até quando, pelo que a escala já tem. */
	private static OnCallNow onCallNow(List<Day> ahead, LocalDate today) {
		if (ahead.isEmpty() || !ahead.getFirst().date().equals(today) || ahead.getFirst().onCallEmployeeId() == null) {
			return null;
		}
		Long employeeId = ahead.getFirst().onCallEmployeeId();
		LocalDate until = today;
		for (Day day : ahead) {
			if (!employeeId.equals(day.onCallEmployeeId())) {
				break;
			}
			until = day.date();
		}
		return new OnCallNow(employeeId, until);
	}

	/**
	 * O próximo fim de semana ou feriado, e o domingo junto do sábado.
	 *
	 * @param employeeId só os dias em que esta pessoa trabalha; nulo para todos
	 */
	private static List<Day> nextSpecial(List<Day> ahead, Long employeeId) {
		for (int index = 0; index < ahead.size(); index++) {
			Day day = ahead.get(index);
			if (!isSpecial(day) || employeeId != null && statusOf(day, employeeId) != AssignmentStatus.WORK) {
				continue;
			}
			if (employeeId == null && day.date().getDayOfWeek() == DayOfWeek.SATURDAY && index + 1 < ahead.size()) {
				return List.of(day, ahead.get(index + 1));
			}
			return List.of(day);
		}
		return List.of();
	}

	private static NextOff nextOff(List<Day> ahead, Long employeeId) {
		return ahead.stream()
			.filter(day -> {
				AssignmentStatus status = statusOf(day, employeeId);
				return status != null && status != AssignmentStatus.WORK;
			})
			.findFirst()
			.map(day -> new NextOff(day.date(), statusOf(day, employeeId)))
			.orElse(null);
	}

	/** Dias seguidos sem ninguém trabalhando, plantonistas de férias ou ausentes e semanas sem a folga fixa. */
	/** @param publishedWeeks os publicados desde a segunda-feira desta semana */
	private static List<Warning> warnings(LocalDate today, List<Person> people, List<Day> published,
			List<Day> publishedWeeks) {
		List<Warning> nobody = new ArrayList<>();
		List<Warning> onCall = new ArrayList<>();
		for (Day day : published) {
			if (day.assignments().stream().noneMatch(assignment -> assignment.status() == AssignmentStatus.WORK)) {
				extend(nobody, new Warning(WarningKind.NOBODY_WORKING, day.date(), day.date(), null, null));
			}
			AssignmentStatus status = day.onCallEmployeeId() == null ? null : statusOf(day, day.onCallEmployeeId());
			if (status == AssignmentStatus.VACATION || status == AssignmentStatus.ABSENCE) {
				extend(onCall,
						new Warning(WarningKind.ON_CALL_AWAY, day.date(), day.date(), day.onCallEmployeeId(), status));
			}
		}
		List<Warning> all = new ArrayList<>(nobody);
		all.addAll(onCall);
		WeekdaysOff.missing(people, publishedWeeks)
			.stream()
			// No fim de semana, a semana útil já acabou.
			.filter(week -> !week.friday().isBefore(today))
			.forEach(week -> all.add(new Warning(WarningKind.NO_WEEKDAY_OFF, week.monday(), week.friday(),
					week.employeeId(), null)));
		all.sort((a, b) -> a.firstDate().compareTo(b.firstDate()));
		return all;
	}

	/** Junta o aviso ao anterior, se ele continua no dia seguinte. */
	private static void extend(List<Warning> warnings, Warning next) {
		if (!warnings.isEmpty()) {
			Warning last = warnings.getLast();
			if (last.lastDate().plusDays(1).equals(next.firstDate())
					&& Objects.equals(last.employeeId(), next.employeeId()) && last.status() == next.status()) {
				warnings.set(warnings.size() - 1, new Warning(last.kind(), last.firstDate(), next.lastDate(),
						last.employeeId(), last.status()));
				return;
			}
		}
		warnings.add(next);
	}

	private static boolean isSpecial(Day day) {
		return day.holiday() != null || ScheduleDays.isWeekend(day.date());
	}

	private static AssignmentStatus statusOf(Day day, Long employeeId) {
		return day.assignments()
			.stream()
			.filter(assignment -> assignment.employeeId().equals(employeeId))
			.map(Assignment::status)
			.findFirst()
			.orElse(null);
	}

	/**
	 * @param people quem aparece nos dias a partir de hoje, em ordem alfabética
	 * @param days hoje e os seis dias seguintes, só os que já existem para quem consulta
	 * @param onCall nulo se hoje não tem ninguém de plantão ou ainda não existe
	 * @param nextSpecialDays para admin e RH, o próximo fim de semana ou feriado; para funcionário, o próximo em que ele
	 * trabalha. Vazio se não houver
	 * @param nextOff próximo dia em que o funcionário não trabalha; nulo para admin e RH
	 * @param ownOnCallFrom primeiro dia de plantão do funcionário, a partir de hoje; nulo se não houver
	 * @param holidays os próximos, com o dia da escala, se ele já existe para quem consulta
	 * @param warnings só para admin e RH, dos meses publicados, em ordem de data
	 */
	record DashboardResponse(LocalDate today, List<Person> people, List<Day> days, OnCallNow onCall,
			List<Day> nextSpecialDays, NextOff nextOff, LocalDate ownOnCallFrom, List<UpcomingHoliday> holidays,
			List<Warning> warnings) {
	}

	/** @param until último dia seguido da mesma pessoa, pelo que a escala já tem */
	record OnCallNow(Long employeeId, LocalDate until) {
	}

	record NextOff(LocalDate date, AssignmentStatus status) {
	}

	/** @param day nulo se o dia ainda não existe na escala de quem consulta */
	record UpcomingHoliday(LocalDate date, String name, Day day) {
	}

	/**
	 * Dias seguidos com o mesmo problema.
	 *
	 * @param employeeId nos de plantão e de folga fixa
	 * @param status só nos de plantão
	 */
	record Warning(WarningKind kind, LocalDate firstDate, LocalDate lastDate, Long employeeId,
			AssignmentStatus status) {
	}

	enum WarningKind {

		NOBODY_WORKING,

		/** Plantonista de férias ou ausente. */
		ON_CALL_AWAY,

		/** Pessoa com folga fixa que trabalha em todos os dias úteis da semana, de segunda a sexta. */
		NO_WEEKDAY_OFF

	}

}
