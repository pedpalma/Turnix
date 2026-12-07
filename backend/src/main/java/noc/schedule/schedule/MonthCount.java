package noc.schedule.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import noc.schedule.schedule.MonthReader.Day;
import noc.schedule.schedule.MonthReader.Person;

/**
 * Quantos fins de semana e feriados cada pessoa trabalhou em um mês, e em quantos fins de semana folgou nos dois dias.
 * Um fim de semana conta no mês do domingo: o sábado anterior pode ser do mês anterior, que é publicado antes.
 */
final class MonthCount {

	private MonthCount() {
	}

	/** Primeiro dia que a contagem precisa ler: o sábado antes do primeiro domingo do mês. */
	static LocalDate firstDay(YearMonth month) {
		return month.atDay(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).minusDays(1);
	}

	/** @param days do {@link #firstDay} ao fim do mês */
	static List<PersonCount> count(YearMonth month, List<Person> people, List<Day> days) {
		Map<LocalDate, Day> byDate = new HashMap<>();
		days.forEach(day -> byDate.put(day.date(), day));
		return people.stream().map(person -> {
			int weekends = 0;
			int doubleOffs = 0;
			int holidays = 0;
			for (LocalDate date = month.atDay(1); !date.isAfter(month.atEndOfMonth()); date = date.plusDays(1)) {
				AssignmentStatus status = statusOf(byDate.get(date), person.employeeId());
				if (byDate.containsKey(date) && byDate.get(date).holiday() != null && status == AssignmentStatus.WORK) {
					holidays++;
				}
				if (date.getDayOfWeek() != DayOfWeek.SUNDAY) {
					continue;
				}
				AssignmentStatus saturday = statusOf(byDate.get(date.minusDays(1)), person.employeeId());
				if (saturday == AssignmentStatus.WORK || status == AssignmentStatus.WORK) {
					weekends++;
				}
				else if (saturday == AssignmentStatus.OFF && status == AssignmentStatus.OFF) {
					doubleOffs++;
				}
			}
			return new PersonCount(person.employeeId(), person.name(), weekends, holidays, doubleOffs);
		}).toList();
	}

	/** @return nula se o dia não foi criado ou a pessoa não faz parte da equipe nele */
	private static AssignmentStatus statusOf(Day day, Long employeeId) {
		if (day == null) {
			return null;
		}
		return day.assignments()
			.stream()
			.filter(assignment -> assignment.employeeId().equals(employeeId))
			.map(MonthReader.Assignment::status)
			.findFirst()
			.orElse(null);
	}

	/**
	 * @param weekends fins de semana com trabalho em pelo menos um dos dias
	 * @param holidays feriados com trabalho
	 * @param doubleOffs fins de semana de folga no sábado e no domingo
	 */
	record PersonCount(Long employeeId, String name, int weekends, int holidays, int doubleOffs) {
	}

}
