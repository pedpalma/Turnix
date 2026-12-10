package noc.schedule.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import noc.schedule.holiday.HolidayCalendar;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Leitura da escala. */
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
		return people(month.atDay(1), month.atEndOfMonth());
	}

	/** Quem aparece na escala entre duas datas, em ordem alfabética. */
	List<Person> people(LocalDate first, LocalDate last) {
		return jdbc
			.sql("select e.id, e.name, case when (select fixed_days_off from schedule_rules) then e.fixed_day_off end "
					+ "as fixed_day_off from employee e where exists (select 1 from assignment a "
					+ "where a.employee_id = e.id and a.date between :first and :last) order by lower(e.name), e.id")
			.param("first", first)
			.param("last", last)
			.query((row, number) -> {
				Integer fixedDayOff = row.getObject("fixed_day_off", Integer.class);
				return new Person(row.getLong("id"), row.getString("name"),
						fixedDayOff == null ? null : DayOfWeek.of(fixedDayOff));
			})
			.list();
	}

	/** Nomes na escala, inclusive de quem já saiu dela. */
	Map<Long, String> names(Collection<Long> employeeIds) {
		if (employeeIds.isEmpty()) {
			return Map.of();
		}
		return jdbc.sql("select id, name from employee where id in (:ids)")
			.param("ids", employeeIds)
			.query((row, number) -> Map.entry(row.getLong("id"), row.getString("name")))
			.list()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
	}

	List<Day> days(YearMonth month) {
		return days(month.atDay(1), month.atEndOfMonth());
	}

	/** Os dias já criados entre duas datas, em ordem. */
	List<Day> days(LocalDate first, LocalDate last) {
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
			.sql("select date, on_call_employee_id, note, version from schedule_day "
					+ "where date between :first and :last order by date")
			.param("first", first)
			.param("last", last)
			.query((row, number) -> {
				LocalDate date = row.getObject("date", LocalDate.class);
				return new Day(date, holidayNames.get(date), row.getObject("on_call_employee_id", Long.class),
						row.getString("note"), row.getInt("version"), assignments.getOrDefault(date, List.of()));
			})
			.list();
	}

	/** @param fixedDayOff dia útil de folga fixa; nulo se a pessoa não tem ou se a folga fixa está desligada */
	record Person(Long employeeId, String name, DayOfWeek fixedDayOff) {
	}

	/**
	 * @param holiday nome do feriado, ou nulo
	 * @param onCallEmployeeId nulo se não há ninguém de plantão
	 * @param note observação para toda a equipe, ou nula
	 * @param version para conferir, ao salvar, se o dia mudou depois da consulta
	 * @param assignments só de quem faz parte da equipe no dia
	 */
	record Day(LocalDate date, String holiday, Long onCallEmployeeId, String note, int version,
			List<Assignment> assignments) {
	}

	record Assignment(Long employeeId, AssignmentStatus status) {
	}

}
