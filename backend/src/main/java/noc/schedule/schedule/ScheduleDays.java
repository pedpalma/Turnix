package noc.schedule.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeField;
import noc.schedule.holiday.HolidayCalendar;
import noc.schedule.schedule.MonthReader.Day;
import noc.schedule.swap.OpenSwaps;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mudanças em vários dias da escala de uma vez. Só alcançam os dias dos meses já criados. Quem chama precisa ter a
 * trava das mudanças e registra no histórico o que os métodos devolvem. Toda mudança aumenta a versão do dia, e as
 * trocas abertas que envolvem um dia de uma pessoa que mudou deixam de valer.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class ScheduleDays {

	private static final String ON_TEAM = "e.start_date <= d.date and (e.end_date is null or e.end_date >= d.date)";

	/** Se a pessoa {@code e} tem folga fixa no dia {@code date}, pelas regras de agora. */
	private static final String FIXED_DAY_OFF = "coalesce((select fixed_days_off from schedule_rules) "
			+ "and e.fixed_day_off = extract(isodow from %s), false)";

	private final JdbcClient jdbc;

	private final HolidayCalendar holidays;

	private final OpenSwaps openSwaps;

	ScheduleDays(JdbcClient jdbc, HolidayCalendar holidays, OpenSwaps openSwaps) {
		this.jdbc = jdbc;
		this.holidays = holidays;
		this.openSwaps = openSwaps;
	}

	void create(LocalDate first, LocalDate last) {
		jdbc.sql("insert into schedule_day (date) select generate_series(:first, :last, interval '1 day')::date")
			.param("first", first)
			.param("last", last)
			.update();
		fillMissing(first);
	}

	/**
	 * Completa a escala de quem faz parte da equipe e ainda não está nela, com o padrão: trabalho de segunda a sexta,
	 * menos no dia de folga fixa, e folga nos fins de semana e feriados. O que já existe não muda.
	 */
	public List<Change> fillMissing(LocalDate from) {
		List<LocalDate> dates = jdbc.sql("select date from schedule_day where date >= :from order by date")
			.param("from", from)
			.query(LocalDate.class)
			.list();
		if (dates.isEmpty()) {
			return List.of();
		}
		Map<Boolean, List<LocalDate>> bySpecial = partitionBySpecial(dates);
		List<Change> changes = new ArrayList<>(
				fill(bySpecial.get(false), "case when " + FIXED_DAY_OFF.formatted("d.date") + " then 'OFF' else 'WORK' end"));
		changes.addAll(fill(bySpecial.get(true), "'OFF'"));
		return touch(changes);
	}

	/** Separa os fins de semana e feriados, com true, dos dias em que o padrão é trabalhar. */
	private Map<Boolean, List<LocalDate>> partitionBySpecial(List<LocalDate> dates) {
		Map<LocalDate, String> holidayNames = holidays.between(dates.getFirst(), dates.getLast());
		return dates.stream()
			.collect(Collectors.partitioningBy(date -> isWeekend(date) || holidayNames.containsKey(date)));
	}

	/** @param status expressão SQL com a situação inicial de {@code e} em {@code d} */
	private List<Change> fill(List<LocalDate> dates, String status) {
		if (dates.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("insert into assignment (employee_id, date, status) select e.id, d.date, " + status
				+ " from schedule_day d join employee e on " + ON_TEAM + " where d.date in (:dates) "
				+ "on conflict do nothing returning employee_id, date, status")
			.param("dates", dates)
			.query((row, number) -> new Change(row.getLong("employee_id"), row.getObject("date", LocalDate.class),
					ChangeField.JOINED, null, row.getString("status")))
			.list();
	}

	/**
	 * Tira a pessoa da escala. Os dias de plantão que a ordem dava a ela ficam sem ninguém até haver outra. Os
	 * escolhidos à mão voltam a quem a ordem dá.
	 */
	public List<Change> removeEmployee(Long employeeId, LocalDate lastDay) {
		List<Change> changes = new ArrayList<>(jdbc
			.sql("delete from assignment where employee_id = :id and date > :lastDay returning date, status")
			.param("id", employeeId)
			.param("lastDay", lastDay)
			.query((row, number) -> new Change(employeeId, row.getObject("date", LocalDate.class), ChangeField.LEFT,
					row.getString("status"), null))
			.list());
		changes.addAll(jdbc
			.sql("update schedule_day set on_call_employee_id = nullif(rotation_employee_id, :id), "
					+ "on_call_manual = false where on_call_employee_id = :id and date > :lastDay "
					+ "returning date, on_call_employee_id as new_id")
			.param("id", employeeId)
			.param("lastDay", lastDay)
			.query((row, number) -> Change.onCall(row.getObject("date", LocalDate.class), employeeId,
					row.getObject("new_id", Long.class)))
			.list());
		jdbc.sql("update schedule_day set rotation_employee_id = null "
				+ "where rotation_employee_id = :id and date > :lastDay")
			.param("id", employeeId)
			.param("lastDay", lastDay)
			.update();
		return touch(changes);
	}

	/** Em dia de semana, quem trabalharia passa para folga, e o admin define quem vem. */
	public List<Change> startHoliday(LocalDate date) {
		return replaceStatus(date, "WORK", "OFF");
	}

	/** Em dia de semana, quem estava de folga volta ao padrão, que é trabalhar, menos quem tem folga fixa no dia. */
	public List<Change> endHoliday(LocalDate date) {
		return replaceStatus(date, "OFF", "WORK", "not " + FIXED_DAY_OFF.formatted("a.date"));
	}

	private List<Change> replaceStatus(LocalDate date, String from, String to) {
		return replaceStatus(date, from, to, "true");
	}

	/** @param condition expressão SQL sobre a pessoa {@code e} e a escala {@code a} */
	private List<Change> replaceStatus(LocalDate date, String from, String to, String condition) {
		// O dia virou feriado ou deixou de ser, mesmo que nenhuma situação mude.
		increaseVersion(Set.of(date));
		if (isWeekend(date)) {
			return List.of();
		}
		List<Change> changes = jdbc
			.sql("update assignment a set status = :to from employee e where e.id = a.employee_id "
					+ "and a.date = :date and a.status = :from and " + condition + " returning a.employee_id")
			.param("to", to)
			.param("date", date)
			.param("from", from)
			.query((row, number) -> new Change(row.getLong("employee_id"), date, ChangeField.STATUS, from, to))
			.list();
		openSwaps.invalidate(changes);
		return changes;
	}

	/**
	 * Muda a situação de uma pessoa nos dias informados em que ela faz parte da equipe.
	 *
	 * @param status nula para voltar ao padrão: trabalho de segunda a sexta, menos no dia de folga fixa, e folga nos
	 * fins de semana e feriados
	 */
	public List<Change> setStatus(Long employeeId, List<LocalDate> dates, AssignmentStatus status) {
		if (status != null) {
			return touch(replaceStatus(employeeId, dates, status, null));
		}
		Map<Boolean, List<LocalDate>> bySpecial = partitionBySpecial(dates);
		DayOfWeek fixedDayOff = fixedDayOff(employeeId);
		Map<Boolean, List<LocalDate>> weekdays = bySpecial.get(false)
			.stream()
			.collect(Collectors.partitioningBy(date -> date.getDayOfWeek() == fixedDayOff));
		List<Change> changes = new ArrayList<>(
				replaceStatus(employeeId, weekdays.get(false), AssignmentStatus.WORK, null));
		changes.addAll(replaceStatus(employeeId, weekdays.get(true), AssignmentStatus.OFF, null));
		changes.addAll(replaceStatus(employeeId, bySpecial.get(true), AssignmentStatus.OFF, null));
		return touch(changes);
	}

	/**
	 * Leva a mudança do dia de folga fixa de uma pessoa aos meses em rascunho, a partir de uma data. Só mudam os dias
	 * que continuam como o padrão anterior os deixou: os outros foram mudados à mão. Os feriados ficam como estão.
	 *
	 * @param oldDay dia que valia, ou nulo se não havia folga fixa
	 * @param newDay dia que passa a valer, ou nulo se deixa de haver folga fixa
	 */
	public List<Change> moveFixedDayOff(Long employeeId, DayOfWeek oldDay, DayOfWeek newDay, LocalDate from) {
		if (oldDay == newDay) {
			return List.of();
		}
		List<Change> changes = new ArrayList<>();
		if (oldDay != null) {
			changes.addAll(replaceStatus(employeeId, draftWeekdays(oldDay, from), AssignmentStatus.WORK,
					AssignmentStatus.OFF));
		}
		if (newDay != null) {
			changes.addAll(replaceStatus(employeeId, draftWeekdays(newDay, from), AssignmentStatus.OFF,
					AssignmentStatus.WORK));
		}
		return touch(changes);
	}

	/** Os dias da semana informada, menos os feriados, nos meses em rascunho e a partir de uma data. */
	private List<LocalDate> draftWeekdays(DayOfWeek day, LocalDate from) {
		List<LocalDate> dates = jdbc
			.sql("select d.date from schedule_day d join schedule_month m on m.first_day = date_trunc('month', d.date) "
					+ "where m.status = 'DRAFT' and d.date >= :from and extract(isodow from d.date) = :day "
					+ "order by d.date")
			.param("from", from)
			.param("day", day.getValue())
			.query(LocalDate.class)
			.list();
		if (dates.isEmpty()) {
			return dates;
		}
		Map<LocalDate, String> holidayNames = holidays.between(dates.getFirst(), dates.getLast());
		return dates.stream().filter(date -> !holidayNames.containsKey(date)).toList();
	}

	/** O dia de folga fixa da pessoa, se a folga fixa está ligada. */
	private DayOfWeek fixedDayOff(Long employeeId) {
		return jdbc.sql("select fixed_day_off from employee where id = :id and fixed_day_off is not null "
				+ "and (select fixed_days_off from schedule_rules)")
			.param("id", employeeId)
			.query(Integer.class)
			.optional()
			.map(DayOfWeek::of)
			.orElse(null);
	}

	/** @param onlyFrom só muda os dias com esta situação; nula para todos */
	private List<Change> replaceStatus(Long employeeId, List<LocalDate> dates, AssignmentStatus status,
			AssignmentStatus onlyFrom) {
		if (dates.isEmpty()) {
			return List.of();
		}
		return jdbc
			.sql("update assignment a set status = :status from assignment old "
					+ "where old.employee_id = a.employee_id and old.date = a.date and a.employee_id = :id "
					+ "and a.date in (:dates) and a.status <> :status "
					+ "and (cast(:from as varchar) is null or a.status = cast(:from as varchar)) "
					+ "returning a.date, old.status as old_status")
			.param("status", status.name())
			.param("id", employeeId)
			.param("dates", dates)
			.param("from", onlyFrom == null ? null : onlyFrom.name())
			.query((row, number) -> new Change(employeeId, row.getObject("date", LocalDate.class), ChangeField.STATUS,
					row.getString("old_status"), status.name()))
			.list();
	}

	/**
	 * Troca o plantão e a observação de um dia. Um plantão diferente do que a ordem dá passa a valer como escolhido à
	 * mão, e voltar a quem ela dá desfaz isso.
	 *
	 * @param onCallEmployeeId nulo para deixar o dia sem ninguém
	 */
	List<Change> update(Day day, Long onCallEmployeeId, String note) {
		List<Change> changes = touch(List.of(Change.onCall(day.date(), day.onCallEmployeeId(), onCallEmployeeId),
				Change.onDate(day.date(), ChangeField.NOTE, day.note(), note)));
		if (!Objects.equals(day.onCallEmployeeId(), onCallEmployeeId)) {
			jdbc.sql("update schedule_day set on_call_employee_id = cast(:id as bigint), "
					+ "on_call_manual = rotation_employee_id is distinct from cast(:id as bigint) where date = :date")
				.param("id", onCallEmployeeId)
				.param("date", day.date())
				.update();
		}
		jdbc.sql("update schedule_day set note = cast(:note as varchar) where date = :date")
			.param("note", note)
			.param("date", day.date())
			.update();
		return changes;
	}

	/** Deixa só o que mudou de verdade, aumenta a versão dos dias e encerra as trocas afetadas. */
	private List<Change> touch(List<Change> changes) {
		List<Change> real = changes.stream()
			.filter(change -> !Objects.equals(change.oldValue(), change.newValue()))
			.toList();
		if (!real.isEmpty()) {
			increaseVersion(real.stream().map(Change::date).collect(Collectors.toSet()));
			openSwaps.invalidate(real);
		}
		return real;
	}

	private void increaseVersion(Set<LocalDate> dates) {
		jdbc.sql("update schedule_day set version = version + 1 where date in (:dates)").param("dates", dates).update();
	}

	/**
	 * Leva a ordem do plantão aos dias entre duas datas, menos aos que a pessoa não faz parte da equipe, que ficam sem
	 * ninguém. Os escolhidos à mão guardam quem a ordem dá, mas o plantão deles não muda.
	 *
	 * @param employeeId nulo para deixar os dias sem ninguém
	 */
	public List<Change> putOnCall(Long employeeId, LocalDate first, LocalDate last) {
		jdbc.sql("update schedule_day d set rotation_employee_id = "
				+ "(select e.id from employee e where e.id = cast(:id as bigint) and " + ON_TEAM + ") "
				+ "where d.date between :first and :last")
			.param("id", employeeId)
			.param("first", first)
			.param("last", last)
			.update();
		return touch(jdbc.sql("update schedule_day d set on_call_employee_id = d.rotation_employee_id "
				+ "from schedule_day old where old.date = d.date and d.date between :first and :last "
				+ "and not d.on_call_manual returning d.date, old.on_call_employee_id as old_id, "
				+ "d.on_call_employee_id as new_id")
			.param("first", first)
			.param("last", last)
			.query((row, number) -> Change.onCall(row.getObject("date", LocalDate.class),
					row.getObject("old_id", Long.class), row.getObject("new_id", Long.class)))
			.list());
	}

	/**
	 * Quem a ordem do plantão deu para um dia, mesmo que outra pessoa tenha sido escolhida à mão.
	 *
	 * @return vazio se o dia não foi criado, ou com um conteúdo vazio se a ordem não deu ninguém
	 */
	Optional<Optional<Long>> rotationAt(LocalDate date) {
		return jdbc.sql("select rotation_employee_id from schedule_day where date = :date")
			.param("date", date)
			.query((row, number) -> Optional.ofNullable(row.getObject(1, Long.class)))
			.optional();
	}

	/** Primeiro dia criado. */
	Optional<LocalDate> firstDay() {
		return jdbc.sql("select date from schedule_day order by date limit 1").query(LocalDate.class).optional();
	}

	/** Último dia criado. */
	public Optional<LocalDate> lastDay() {
		return jdbc.sql("select date from schedule_day order by date desc limit 1").query(LocalDate.class).optional();
	}

	public static boolean isWeekend(LocalDate date) {
		return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
	}

}
