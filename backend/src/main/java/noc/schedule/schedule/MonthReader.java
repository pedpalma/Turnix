package noc.schedule.schedule;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import noc.schedule.holiday.HolidayCalendar;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Leitura da escala de um mês inteiro. */
@Component
class MonthReader {

	private final JdbcClient jdbc;

	private final HolidayCalendar holidays;

	MonthReader(JdbcClient jdbc, HolidayCalendar holidays) {
		this.jdbc = jdbc;
		this.holidays = holidays;
	}

	/** Quem aparece na escala do mês, em ordem alfabética. */
	List<Person> people(YearMonth month) {
		return jdbc.sql("select e.id as employee_id, e.name from employee e where exists (select 1 from assignment a "
				+ "where a.employee_id = e.id and a.date between :first and :last) order by lower(e.name), e.id")
			.param("first", month.atDay(1))
			.param("last", month.atEndOfMonth())
			.query(Person.class)
			.list();
	}

	List<Day> days(YearMonth month) {
		LocalDate first = month.atDay(1);
		LocalDate last = month.atEndOfMonth();
		Map<LocalDate, String> holidayNames = holidays.between(first, last);
		Map<LocalDate, List<Assignment>> assignments = jdbc
			.sql("select a.date, a.employee_id, a.status from assignment a join employee e on e.id = a.employee_id "
					+ "where a.date between :first and :last order by lower(e.name), e.id")
			.param("first", first)
			.param("last", last)
			.query((row, number) -> Map.entry(row.getObject("date", LocalDate.class), new Assignment(
					row.getLong("employee_id"), AssignmentStatus.valueOf(row.getString("status")))))
			.list()
			.stream()
			.collect(Collectors.groupingBy(Map.Entry::getKey,
					Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
		return jdbc
			.sql("select date, on_call_employee_id from schedule_day where date between :first and :last order by date")
			.param("first", first)
			.param("last", last)
			.query((row, number) -> {
				LocalDate date = row.getObject("date", LocalDate.class);
				return new Day(date, holidayNames.get(date), row.getObject("on_call_employee_id", Long.class),
						assignments.getOrDefault(date, List.of()));
			})
			.list();
	}

	record Person(Long employeeId, String name) {
	}

	/**
	 * @param holiday nome do feriado, ou nulo
	 * @param onCallEmployeeId nulo se não há ninguém de plantão
	 * @param assignments só de quem faz parte da equipe no dia
	 */
	record Day(LocalDate date, String holiday, Long onCallEmployeeId, List<Assignment> assignments) {
	}

	record Assignment(Long employeeId, AssignmentStatus status) {
	}

}
