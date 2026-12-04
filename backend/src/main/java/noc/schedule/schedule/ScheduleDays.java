package noc.schedule.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeField;
import noc.schedule.holiday.HolidayCalendar;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mudanças em vários dias da escala de uma vez. Só alcançam os dias dos meses já criados. Quem chama precisa ter a
 * trava das mudanças e registra no histórico o que os métodos devolvem.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class ScheduleDays {

	private static final String ON_TEAM = "e.start_date <= d.date and (e.end_date is null or e.end_date >= d.date)";

	private final JdbcClient jdbc;

	private final HolidayCalendar holidays;

	ScheduleDays(JdbcClient jdbc, HolidayCalendar holidays) {
		this.jdbc = jdbc;
		this.holidays = holidays;
	}

	void create(LocalDate first, LocalDate last) {
		jdbc.sql("insert into schedule_day (date) select generate_series(:first, :last, interval '1 day')::date")
			.param("first", first)
			.param("last", last)
			.update();
		fillMissing(first);
	}

	/**
	 * Completa a escala de quem faz parte da equipe e ainda não está nela: trabalho de segunda a sexta e folga nos
	 * fins de semana e feriados. O que já existe não muda.
	 */
	public List<Change> fillMissing(LocalDate from) {
		List<LocalDate> dates = jdbc.sql("select date from schedule_day where date >= :from order by date")
			.param("from", from)
			.query(LocalDate.class)
			.list();
		if (dates.isEmpty()) {
			return List.of();
		}
		Map<LocalDate, String> holidayNames = holidays.between(dates.getFirst(), dates.getLast());
		Map<Boolean, List<LocalDate>> bySpecial = dates.stream()
			.collect(Collectors.partitioningBy(date -> isWeekend(date) || holidayNames.containsKey(date)));
		List<Change> changes = new ArrayList<>(fill(bySpecial.get(false), "WORK"));
		changes.addAll(fill(bySpecial.get(true), "OFF"));
		return changes;
	}

	private List<Change> fill(List<LocalDate> dates, String status) {
		if (dates.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("insert into assignment (employee_id, date, status) select e.id, d.date, :status "
				+ "from schedule_day d join employee e on " + ON_TEAM + " where d.date in (:dates) "
				+ "on conflict do nothing returning employee_id, date")
			.param("status", status)
			.param("dates", dates)
			.query((row, number) -> new Change(row.getLong("employee_id"), row.getObject("date", LocalDate.class),
					ChangeField.JOINED, null, status))
			.list();
	}

	/** Tira a pessoa da escala. Os dias em que ela estaria de plantão ficam sem ninguém até haver outra. */
	public List<Change> removeEmployee(Long employeeId, LocalDate lastDay) {
		List<Change> changes = new ArrayList<>(jdbc
			.sql("delete from assignment where employee_id = :id and date > :lastDay returning date, status")
			.param("id", employeeId)
			.param("lastDay", lastDay)
			.query((row, number) -> new Change(employeeId, row.getObject("date", LocalDate.class), ChangeField.LEFT,
					row.getString("status"), null))
			.list());
		changes.addAll(jdbc
			.sql("update schedule_day set on_call_employee_id = null "
					+ "where on_call_employee_id = :id and date > :lastDay returning date")
			.param("id", employeeId)
			.param("lastDay", lastDay)
			.query((row, number) -> Change.onCall(row.getObject("date", LocalDate.class), employeeId, null))
			.list());
		return changes;
	}

	/** Em dia de semana, quem trabalharia passa para folga, e o admin define quem vem. */
	public List<Change> startHoliday(LocalDate date) {
		return replaceStatus(date, "WORK", "OFF");
	}

	/** Em dia de semana, quem estava de folga volta ao padrão, que é trabalhar. */
	public List<Change> endHoliday(LocalDate date) {
		return replaceStatus(date, "OFF", "WORK");
	}

	private List<Change> replaceStatus(LocalDate date, String from, String to) {
		if (isWeekend(date)) {
			return List.of();
		}
		return jdbc
			.sql("update assignment set status = :to where date = :date and status = :from returning employee_id")
			.param("to", to)
			.param("date", date)
			.param("from", from)
			.query((row, number) -> new Change(row.getLong("employee_id"), date, ChangeField.STATUS, from, to))
			.list();
	}

	/**
	 * Coloca a pessoa de plantão entre duas datas, menos nos dias em que ela não faz parte da equipe.
	 *
	 * @param employeeId nulo para deixar os dias sem ninguém
	 */
	public List<Change> putOnCall(Long employeeId, LocalDate first, LocalDate last) {
		return jdbc.sql("update schedule_day d set on_call_employee_id = "
				+ "(select e.id from employee e where e.id = cast(:id as bigint) and " + ON_TEAM + ") "
				+ "from schedule_day old where old.date = d.date and d.date between :first and :last "
				+ "returning d.date, old.on_call_employee_id as old_id, d.on_call_employee_id as new_id")
			.param("id", employeeId)
			.param("first", first)
			.param("last", last)
			.query((row, number) -> Change.onCall(row.getObject("date", LocalDate.class),
					row.getObject("old_id", Long.class), row.getObject("new_id", Long.class)))
			.list();
	}

	/**
	 * Quem está de plantão em um dia.
	 *
	 * @return vazio se o dia não foi criado, ou com um conteúdo vazio se não há ninguém de plantão
	 */
	Optional<Optional<Long>> onCallAt(LocalDate date) {
		return jdbc.sql("select on_call_employee_id from schedule_day where date = :date")
			.param("date", date)
			.query((row, number) -> Optional.ofNullable(row.getObject(1, Long.class)))
			.optional();
	}

	/** Último dia criado. */
	public Optional<LocalDate> lastDay() {
		return jdbc.sql("select date from schedule_day order by date desc limit 1").query(LocalDate.class).optional();
	}

	private static boolean isWeekend(LocalDate date) {
		return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
	}

}
