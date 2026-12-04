package noc.schedule.holiday;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NationalHolidaysTests {

	// Inclui as Páscoas mais cedo (2008) e mais tarde (2038) deste século até 2100.
	@ParameterizedTest
	@ValueSource(strings = { "2008-03-21", "2024-03-29", "2025-04-18", "2026-04-03", "2027-03-26",
			"2028-04-14", "2038-04-23", "2049-04-16", "2076-04-17" })
	void calculatesGoodFriday(LocalDate date) {
		assertThat(NationalHolidays.of(date.getYear())).containsEntry(date, "Sexta-feira Santa");
	}

	@Test
	void hasTenHolidaysAYear() {
		assertThat(NationalHolidays.of(2027)).hasSize(10)
			.containsEntry(LocalDate.of(2027, 11, 20), "Consciência Negra");
	}

}
