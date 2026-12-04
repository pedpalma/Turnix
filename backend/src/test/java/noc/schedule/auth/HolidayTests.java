package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class HolidayTests extends AuthTestSupport {

	private static final String HOLIDAYS = "/api/v1/holidays";

	private Cookie admin;

	@BeforeEach
	void enterAsAdmin() throws Exception {
		// Ainda 14/01 em São Paulo.
		clock.set(Instant.parse("2027-01-15T01:00:00Z"));
		createAdmin("admin");
		admin = sessionOf("admin");
	}

	@Test
	void onlyAdminsReachTheRoutes() throws Exception {
		createEmployee("ana.lima", "Ana");
		createFirstAccessEmployee("bia.reis", "Bia");
		Cookie employee = sessionOf("ana.lima");
		Cookie firstAccess = sessionOf("bia.reis");

		for (MockHttpServletRequestBuilder request : everyRoute()) {
			mockMvc.perform(request).andExpect(status().isUnauthorized());
			mockMvc.perform(request.cookie(employee))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		}
		for (MockHttpServletRequestBuilder request : everyRoute()) {
			mockMvc.perform(request.cookie(firstAccess))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
		}
	}

	private static List<MockHttpServletRequestBuilder> everyRoute() {
		return List.of(get(HOLIDAYS), write(post(HOLIDAYS), "{}"), write(delete(HOLIDAYS + "/2027-02-09"), ""));
	}

	@Test
	void listsNationalAndManualHolidaysInOrder() throws Exception {
		add("2027-02-09", "  Carnaval ").andExpect(status().isCreated())
			.andExpect(jsonPath("$.date").value("2027-02-09"))
			.andExpect(jsonPath("$.name").value("Carnaval"))
			.andExpect(jsonPath("$.source").value("MANUAL"))
			.andExpect(jsonPath("$.removable").value(true));
		add("2028-02-29", "Carnaval").andExpect(status().isCreated());

		list("").andExpect(jsonPath("$.length()").value(11))
			.andExpect(jsonPath("$[0:3].date").value(contains("2027-01-01", "2027-02-09", "2027-03-26")))
			.andExpect(jsonPath("$[0].source").value("NATIONAL"))
			.andExpect(jsonPath("$[0].removable").value(false));
		list("?year=2028").andExpect(jsonPath("$.length()").value(11))
			.andExpect(jsonPath("$[1].date").value("2028-02-29"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "1999", "2101", "abc" })
	void refusesAnInvalidYear(String year) throws Exception {
		mockMvc.perform(get(HOLIDAYS + "?year=" + year).cookie(admin)).andExpect(status().isBadRequest());
	}

	@Test
	void pointsOutEveryInvalidFieldAtOnce() throws Exception {
		mockMvc.perform(write(post(HOLIDAYS), "{}").cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").value("Informe o nome."))
			.andExpect(jsonPath("$.errors.date").value("Informe a data."));
		add("2027-02-30", "A".repeat(61)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").value("O nome é longo demais."))
			.andExpect(jsonPath("$.errors.date").value("Informe a data."));
	}

	@ParameterizedTest
	@CsvSource({ "2027-01-14, 400", "2027-01-15, 201", "2028-12-31, 201", "2029-01-02, 400", "+999999999-12-31, 400" })
	void acceptsDatesFromTomorrowToTheEndOfNextYear(String date, int expected) throws Exception {
		add(date, "Feriado").andExpect(status().is(expected));
	}

	@Test
	void refusesADateThatIsAlreadyAHoliday() throws Exception {
		add("2027-09-07", "Outro").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.date").value("7 de setembro já é feriado: Independência."));
		add("2027-02-09", "Carnaval").andExpect(status().isCreated());
		add("2027-02-09", "Outro").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.date").value("9 de fevereiro já é feriado: Carnaval."));
		assertThat(jdbc.queryForObject("select name from holiday", String.class)).isEqualTo("Carnaval");
	}

	@Test
	void removesOnlyManualHolidaysThatHaveNotArrived() throws Exception {
		add("2027-02-09", "Carnaval");
		add("2027-02-10", "Cinzas");

		remove("2027-02-10").andExpect(status().isNoContent());
		remove("2027-02-10").andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Feriado não encontrado."));
		remove("2027-12-25").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("NATIONAL_HOLIDAY"));
		remove("abc").andExpect(status().isBadRequest());
		remove("+999999999-12-31").andExpect(status().isNotFound());
		remove("-9999-06-01").andExpect(status().isNotFound());

		clock.set(Instant.parse("2027-02-09T03:00:00Z"));
		admin = sessionOf("admin");
		list("").andExpect(jsonPath("$[1].removable").value(false));
		remove("2027-02-09").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAST_HOLIDAY"));
	}

	@Test
	void simultaneousAdditionsDoNotReplaceEachOther() throws Exception {
		for (int day = 1; day <= 10; day++) {
			String date = "2027-06-%02d".formatted(day);
			var start = new CyclicBarrier(2);
			try (var executor = Executors.newFixedThreadPool(2)) {
				var results = Stream.of("Um", "Outro").map(name -> executor.submit(() -> {
					start.await();
					return add(date, name).andReturn().getResponse().getStatus();
				})).toList();
				assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(201, 400);
			}
		}
	}

	private ResultActions list(String query) throws Exception {
		return mockMvc.perform(get(HOLIDAYS + query).cookie(admin)).andExpect(status().isOk());
	}

	private ResultActions add(String date, String name) throws Exception {
		return mockMvc.perform(write(post(HOLIDAYS), """
				{"date": "%s", "name": "%s"}
				""".formatted(date, name)).cookie(admin));
	}

	private ResultActions remove(String date) throws Exception {
		return mockMvc.perform(write(delete(HOLIDAYS + "/" + date), "").cookie(admin));
	}

}
