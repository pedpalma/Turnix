package noc.schedule.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import noc.schedule.schedule.MonthReader.Assignment;
import noc.schedule.schedule.MonthReader.Day;
import noc.schedule.schedule.MonthReader.Person;

/** Semanas em que alguém com folga fixa ficou sem folga no meio da semana. */
final class WeekdaysOff {

	private WeekdaysOff() {
	}

	/**
	 * Só conta a semana com os cinco dias úteis entre os informados, e em que a pessoa faz parte da equipe no dia de
	 * folga fixa. Uma semana pela metade não é julgada: a folga pode estar na parte que ficou de fora. Folga em feriado não conta: o feriado não substitui a folga fixa. Férias e ausência contam como dia
	 * sem trabalho.
	 *
	 * @param days em ordem de data
	 * @return uma semana por pessoa, em ordem de data
	 */
	static List<MissingWeek> missing(List<Person> people, List<Day> days) {
		Map<LocalDate, List<Day>> weeks = new TreeMap<>();
		for (Day day : days) {
			if (!ScheduleDays.isWeekend(day.date())) {
				weeks.computeIfAbsent(day.date().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
						monday -> new ArrayList<>())
					.add(day);
			}
		}
		List<MissingWeek> missing = new ArrayList<>();
		weeks.forEach((monday, weekdays) -> {
			if (weekdays.size() < 5) {
				return;
			}
			for (Person person : people) {
				if (person.fixedDayOff() != null && worksTheWholeWeek(person, weekdays)) {
					missing.add(new MissingWeek(person.employeeId(), monday, monday.plusDays(4)));
				}
			}
		});
		return missing;
	}

	private static boolean worksTheWholeWeek(Person person, List<Day> weekdays) {
		boolean fixedDayShown = weekdays.stream()
			.anyMatch(day -> day.date().getDayOfWeek() == person.fixedDayOff()
					&& statusOf(day, person.employeeId()) != null);
		if (!fixedDayShown) {
			return false;
		}
		return weekdays.stream()
			.filter(day -> day.holiday() == null)
			.map(day -> statusOf(day, person.employeeId()))
			.allMatch(status -> status == null || status == AssignmentStatus.WORK);
	}

	private static AssignmentStatus statusOf(Day day, Long employeeId) {
		return day.assignments()
			.stream()
			.filter(assignment -> assignment.employeeId().equals(employeeId))
			.map(Assignment::status)
			.findFirst()
			.orElse(null);
	}

	/** @param monday e friday, da semana */
	record MissingWeek(Long employeeId, LocalDate monday, LocalDate friday) {
	}

}
