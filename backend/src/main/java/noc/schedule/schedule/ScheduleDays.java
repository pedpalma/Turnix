package noc.schedule.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import noc.schedule.holiday.HolidayCalendar;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mudanças em vários dias da escala de uma vez. Só alcançam os dias dos meses já criados. Quem chama precisa ter a
 * trava das mudanças.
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
	public void fillMissing(LocalDate from) {
		List<LocalDate> dates = jdbc.sql("select date from schedule_day where date >= :from order by date")
			.param("from", from)
			.query(LocalDate.class)
			.list();
		if (dates.isEmpty()) {
			return;
		}
		Map<LocalDate, String> holidayNames = holidays.between(dates.getFirst(), dates.getLast());
		Map<Boolean, List<LocalDate>> bySpecial = dates.stream()
			.collect(Collectors.partitioningBy(date -> isWeekend(date) || holidayNames.containsKey(date)));
		fill(bySpecial.get(false), "WORK");
		fill(bySpecial.get(true), "OFF");
	}

	private void fill(List<LocalDate> dates, String status) {
		if (dates.isEmpty()) {
			return;
		}
		jdbc.sql("insert into assignment (employee_id, date, status) select e.id, d.date, :status "
				+ "from schedule_day d join employee e on " + ON_TEAM + " where d.date in (:dates) "
				+ "on conflict do nothing")
			.param("status", status)
			.param("dates", dates)
			.update();
	}

	/** Tira a pessoa da escala. Os dias em que ela estaria de plantão ficam sem ninguém até haver outra. */
	public void removeEmployee(Long employeeId, LocalDate lastDay) {
		jdbc.sql("delete from assignment where employee_id = :id and date > :lastDay")
			.param("id", employeeId)
			.param("lastDay", lastDay)
			.update();
		jdbc.sql("update schedule_day set on_call_employee_id = null "
				+ "where on_call_employee_id = :id and date > :lastDay")
			.param("id", employeeId)
			.param("lastDay", lastDay)
			.update();
	}

	/** Em dia de semana, quem trabalharia passa para folga, e o admin define quem vem. */
	public void startHoliday(LocalDate date) {
		replaceStatus(date, "WORK", "OFF");
	}

	/** Em dia de semana, quem estava de folga volta ao padrão, que é trabalhar. */
	public void endHoliday(LocalDate date) {
		replaceStatus(date, "OFF", "WORK");
	}

	private void replaceStatus(LocalDate date, String from, String to) {
		if (isWeekend(date)) {
			return;
		}
		jdbc.sql("update assignment set status = :to where date = :date and status = :from")
			.param("to", to)
			.param("date", date)
			.param("from", from)
			.update();
	}

	/**
	 * Coloca a pessoa de plantão entre duas datas, menos nos dias em que ela não faz parte da equipe.
	 *
	 * @param employeeId nulo para deixar os dias sem ninguém
	 */
	public void putOnCall(Long employeeId, LocalDate first, LocalDate last) {
		jdbc.sql("update schedule_day d set on_call_employee_id = "
				+ "(select e.id from employee e where e.id = cast(:id as bigint) and " + ON_TEAM + ") "
				+ "where d.date between :first and :last")
			.param("id", employeeId)
			.param("first", first)
			.param("last", last)
			.update();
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
