package noc.schedule.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import noc.schedule.schedule.MonthCount.PersonCount;
import noc.schedule.schedule.MonthReader.Assignment;
import noc.schedule.schedule.MonthReader.Day;
import noc.schedule.schedule.MonthReader.Person;
import org.junit.jupiter.api.Test;

class MonthCountTests {

	private static final YearMonth AUGUST = YearMonth.of(2027, 8);

	private static final Person ANA = new Person(1L, "Ana", null);

	private static final Person BIA = new Person(2L, "Bia", null);

	@Test
	void aWeekendCountsInTheMonthOfItsSunday() {
		// Agosto de 2027 começa num domingo: o sábado do primeiro fim de semana é de julho.
		assertThat(MonthCount.firstDay(AUGUST)).isEqualTo(LocalDate.of(2027, 7, 31));
		assertThat(MonthCount.firstDay(YearMonth.of(2027, 1))).isEqualTo(LocalDate.of(2027, 1, 2));

		List<Day> days = month(Map.of(LocalDate.of(2027, 7, 31), new String[] { "WORK", "OFF" },
				LocalDate.of(2027, 8, 7), new String[] { "VACATION", "OFF" },
				LocalDate.of(2027, 8, 8), new String[] { "VACATION", "OFF" },
				LocalDate.of(2027, 8, 15), new String[] { "OFF", "WORK" },
				LocalDate.of(2027, 8, 28), new String[] { "OFF", "WORK" }));
		List<PersonCount> counts = MonthCount.count(AUGUST, List.of(ANA, BIA), days);

		// Ana: trabalhou no sábado, 31 de julho, e folgou nos fins de semana de 15, 22 e 29; de férias no de 8.
		assertThat(counts).containsExactly(new PersonCount(1L, "Ana", 1, 0, 3),
				new PersonCount(2L, "Bia", 2, 0, 3));
	}

	@Test
	void countsHolidaysWithWork() {
		LocalDate holiday = LocalDate.of(2027, 8, 11);
		List<Day> days = new ArrayList<>(month(Map.of(holiday, new String[] { "WORK", "OFF" })));
		days.replaceAll(day -> day.date().equals(holiday) ? new Day(holiday, "Feriado local", null, null, 0,
				day.assignments()) : day);
		assertThat(MonthCount.count(AUGUST, List.of(ANA, BIA), days)).extracting(PersonCount::holidays)
			.containsExactly(1, 0);
	}

	/**
	 * Do sábado, 31 de julho, ao fim de agosto: trabalho de segunda a sexta e folga nos fins de semana, menos nos dias
	 * informados, com as situações de Ana e Bia.
	 */
	private static List<Day> month(Map<LocalDate, String[]> exceptions) {
		List<Day> days = new ArrayList<>();
		for (LocalDate date = MonthCount.firstDay(AUGUST); !date.isAfter(AUGUST.atEndOfMonth()); date = date
			.plusDays(1)) {
			boolean weekend = date.getDayOfWeek().getValue() >= 6;
			String[] statuses = exceptions.getOrDefault(date,
					weekend ? new String[] { "OFF", "OFF" } : new String[] { "WORK", "WORK" });
			days.add(new Day(date, null, null, null, 0,
					List.of(new Assignment(1L, AssignmentStatus.valueOf(statuses[0])),
							new Assignment(2L, AssignmentStatus.valueOf(statuses[1])))));
		}
		return days;
	}

}
