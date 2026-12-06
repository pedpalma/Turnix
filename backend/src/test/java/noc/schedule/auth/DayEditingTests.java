package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class DayEditingTests extends AuthTestSupport {

	private static final String PERIOD = "/api/v1/assignments/period";

	private Cookie admin;

	private Cookie employee;

	private Account ana;

	private Account bia;

	private Account caio;

	/** Dezembro publicado, janeiro em rascunho, com Ana e Bia no plantão e Caio fora dele. */
	@BeforeEach
	void prepareTwoMonths() throws Exception {
		createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		caio = createEmployee("caio.luz", "Caio");
		jdbc.update("update employee set start_date = '2026-01-01'");
		// Quinta-feira.
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		admin = sessionOf("admin");
		employee = sessionOf("bia.reis");
		putOnCall(ana, bia);
		change(post("/api/v1/months"), "{\"month\": \"2026-12\"}");
		change(post("/api/v1/months"), "{\"month\": \"2027-01\"}");
		change(post("/api/v1/months/2026-12/publish"), "");
		jdbc.execute("truncate change_log, change_log_item");
	}

	@Test
	void onlyAdminsEdit() throws Exception {
		for (MockHttpServletRequestBuilder request : List.of(
				write(put("/api/v1/days/2026-12-22"), day("2026-12-22", "WORK", "WORK", "OFF", id(ana), "")),
				write(patch("/api/v1/assignments"), "{\"days\": [" + special("2026-12-19", caio, "WORK") + "]}"),
				write(post(PERIOD), period(ana, "VACATION", "2026-12-22", "2026-12-23")))) {
			mockMvc.perform(request).andExpect(status().isUnauthorized());
			mockMvc.perform(request.cookie(employee)).andExpect(status().isForbidden());
		}
		assertThat(statusOf(caio, "2026-12-22")).isEqualTo("WORK");
		assertThat(statusOf(caio, "2026-12-19")).isEqualTo("OFF");
	}

	@Test
	void changesTheWholeDay() throws Exception {
		edit("2026-12-22", "OFF", "ABSENCE", "WORK", id(caio), "  Troca  de turno às 14h ")
			.andExpect(status().isNoContent());

		show(employee, "2026-12").andExpect(jsonPath("$.days[21].assignments[*].status")
			.value(contains("OFF", "ABSENCE", "WORK")))
			.andExpect(jsonPath("$.days[21].onCallEmployeeId").value(id(caio)))
			.andExpect(jsonPath("$.days[21].note").value("Troca de turno às 14h"))
			.andExpect(jsonPath("$.days[22].note").value(nullValue()))
			.andExpect(jsonPath("$.days[22].onCallEmployeeId").value(id(ana)));
		log(employee).andExpect(jsonPath("$.entries[*].action").value(contains("DAY_CHANGED")))
			.andExpect(jsonPath("$.entries[0].items[*].field").value(contains("STATUS", "STATUS", "ON_CALL", "NOTE")))
			.andExpect(jsonPath("$.entries[0].items[*].oldValue").value(contains("WORK", "WORK", "Ana", null)))
			.andExpect(jsonPath("$.entries[0].items[*].newValue")
				.value(contains("OFF", "ABSENCE", "Caio", "Troca de turno às 14h")));

		edit("2026-12-22", "OFF", "ABSENCE", "WORK", null, " ").andExpect(status().isNoContent());
		show(employee, "2026-12").andExpect(jsonPath("$.days[21].onCallEmployeeId").value(nullValue()))
			.andExpect(jsonPath("$.days[21].note").value(nullValue()));
		log(employee).andExpect(jsonPath("$.entries[0].items[*].field").value(contains("ON_CALL", "NOTE")));
	}

	@Test
	void savingWithoutChangesDoesNothing() throws Exception {
		int version = version("2026-12-22");
		edit("2026-12-22", "WORK", "WORK", "WORK", id(ana), "").andExpect(status().isNoContent());
		assertThat(version("2026-12-22")).isEqualTo(version);
		log(admin).andExpect(jsonPath("$.entries").value(empty()));
	}

	@Test
	void editsInADraftStayHiddenFromTheTeam() throws Exception {
		edit("2027-01-05", "WORK", "OFF", "WORK", id(ana), "Só no rascunho").andExpect(status().isNoContent());
		change(post("/api/v1/months/2027-01/publish"), "");
		log(employee).andExpect(jsonPath("$.entries[*].action").value(contains("MONTH_PUBLISHED")));
		log(admin).andExpect(jsonPath("$.entries[*].action").value(contains("MONTH_PUBLISHED", "DAY_CHANGED")));
	}

	@Test
	void refusesAnEditMadeOverAnOlderDay() throws Exception {
		String stale = day("2026-12-22", "WORK", "WORK", "OFF", id(ana), "");
		edit("2026-12-22", "OFF", "WORK", "WORK", id(ana), "").andExpect(status().isNoContent());

		mockMvc.perform(write(put("/api/v1/days/2026-12-22"), stale).cookie(admin))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("DAY_CHANGED"));
		assertThat(statusOf(ana, "2026-12-22")).isEqualTo("OFF");
		assertThat(statusOf(caio, "2026-12-22")).isEqualTo("WORK");
	}

	@Test
	void everyKindOfChangeCountsForTheVersion() throws Exception {
		List<Change> changes = List.of(
				() -> change(post("/api/v1/holidays"), "{\"date\": \"2026-12-22\", \"name\": \"Recesso\"}"),
				() -> change(delete("/api/v1/holidays/2026-12-22"), ""),
				() -> change(post(PERIOD), period(bia, "VACATION", "2026-12-22", "2026-12-22")),
				() -> putOnCall(bia, ana),
				() -> change(post("/api/v1/accounts/" + caio.getId() + "/deactivate"), ""),
				() -> change(post("/api/v1/accounts/" + caio.getId() + "/reactivate"), ""));
		for (Change change : changes) {
			int before = version("2026-12-22");
			change.run();
			assertThat(version("2026-12-22")).isGreaterThan(before);
		}
	}

	@Test
	void simultaneousEditsSaveOnlyOne() throws Exception {
		List<String> bodies = List.of(day("2026-12-22", "OFF", "WORK", "WORK", id(ana), ""),
				day("2026-12-22", "WORK", "OFF", "WORK", id(ana), ""));
		var start = new CyclicBarrier(2);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var results = bodies.stream().map(body -> executor.submit(() -> {
				start.await();
				return mockMvc.perform(write(put("/api/v1/days/2026-12-22"), body).cookie(admin))
					.andReturn()
					.getResponse()
					.getStatus();
			})).toList();
			assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(204, 409);
		}
		assertThat(Stream.of(ana, bia).map(account -> statusOf(account, "2026-12-22")))
			.containsExactlyInAnyOrder("WORK", "OFF");
	}

	@Test
	void aHolidayOnAWeekendAlsoCountsForTheVersion() throws Exception {
		int before = version("2026-12-26");
		change(post("/api/v1/holidays"), "{\"date\": \"2026-12-26\", \"name\": \"Recesso\"}");
		assertThat(version("2026-12-26")).isGreaterThan(before);
	}

	@Test
	void refusesAnIncompleteOrInvalidDay() throws Exception {
		int version = version("2026-12-22");
		String one = "{\"employeeId\": %d, \"status\": \"OFF\"}".formatted(id(ana));
		for (String assignments : List.of("null", "[]", "[" + one + "]", "[" + one + "," + one + "," + one + "]",
				"[null, null, null]")) {
			mockMvc.perform(write(put("/api/v1/days/2026-12-22"), "{\"version\": %d, \"assignments\": %s}"
				.formatted(version, assignments)).cookie(admin))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.assignments").exists());
		}
		edit("2026-12-22", "WORK", "WORK", "SICK", id(ana), "").andExpect(status().isBadRequest());
		edit("2026-12-22", "WORK", "WORK", "WORK", 999L, "").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.onCallEmployeeId").exists());
		edit("2026-12-22", "WORK", "WORK", "WORK", id(ana), "a".repeat(81)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.note").value("Use até 80 caracteres."));
		edit("2026-12-22", "WORK", "WORK", "WORK", id(ana), "a\\u0000b").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.note").exists());
		mockMvc.perform(write(put("/api/v1/days/2026-12-22"), "{}").cookie(admin)).andExpect(status().isConflict());
		assertThat(version("2026-12-22")).isEqualTo(version);
		edit("2026-12-22", "WORK", "WORK", "WORK", id(ana), "a".repeat(80)).andExpect(status().isNoContent());
	}

	@ParameterizedTest
	@ValueSource(strings = { "2026-11-30", "2027-02-01", "+999999999-12-31", "-999999999-01-01" })
	void aDayThatWasNotCreatedDoesNotExist(String date) throws Exception {
		mockMvc.perform(write(put("/api/v1/days/" + date), "{\"version\": 1}").cookie(admin))
			.andExpect(status().isNotFound());
	}

	@Test
	void aNewOrderKeepsTheOnCallChosenByHand() throws Exception {
		edit("2026-12-23", "WORK", "WORK", "WORK", id(caio), "").andExpect(status().isNoContent());
		edit("2026-12-24", "WORK", "WORK", "WORK", id(caio), "").andExpect(status().isNoContent());
		// De volta a quem a ordem já dava: o dia deixa de ser uma exceção.
		edit("2026-12-24", "WORK", "WORK", "WORK", id(ana), "").andExpect(status().isNoContent());
		// Mudar só a observação não torna o plantão uma exceção, nem desfaz uma.
		edit("2026-12-25", "OFF", "OFF", "OFF", id(ana), "Natal").andExpect(status().isNoContent());
		edit("2026-12-23", "WORK", "WORK", "WORK", id(caio), "Combinado").andExpect(status().isNoContent());

		putOnCall(bia, ana);

		assertThat(onCall("2026-12-21", "2026-12-27")).containsExactly("Bia", "Bia", "Caio", "Bia", "Bia", "Bia",
				"Bia");
	}

	@Test
	void daysChosenByHandReturnToTheOrderWhenThePersonLeaves() throws Exception {
		edit("2026-12-18", "WORK", "WORK", "WORK", id(caio), "").andExpect(status().isNoContent());
		edit("2026-12-23", "WORK", "WORK", "WORK", id(caio), "").andExpect(status().isNoContent());

		change(post("/api/v1/accounts/" + caio.getId() + "/deactivate"), "");

		assertThat(onCall("2026-12-18", "2026-12-18")).containsOnly("Bia");
		assertThat(onCall("2026-12-21", "2026-12-27")).containsOnly("Ana");
		putOnCall(bia, ana);
		assertThat(onCall("2026-12-21", "2026-12-27")).containsOnly("Bia");
	}

	/** A semana de 28 de dezembro é da Bia, e janeiro ainda não existe. */
	@ParameterizedTest
	@ValueSource(booleans = { false, true })
	void theNextMonthContinuesTheWeekWithoutTheDaysChosenByHand(boolean caioLeaves) throws Exception {
		jdbc.update("delete from assignment where date >= '2027-01-01'");
		jdbc.update("delete from schedule_day where date >= '2027-01-01'");
		jdbc.update("delete from schedule_month where first_day = '2027-01-01'");
		clock.set(Instant.parse("2026-12-29T15:00:00Z"));
		admin = sessionOf("admin");
		// Contada para trás, a ordem nova daria esta semana a Caio.
		putOnCall(bia, ana, caio);
		edit("2026-12-31", "WORK", "WORK", "WORK", id(caio), "").andExpect(status().isNoContent());
		if (caioLeaves) {
			change(post("/api/v1/accounts/" + caio.getId() + "/deactivate"), "");
			assertThat(onCall("2026-12-31", "2026-12-31")).containsOnly("Bia");
		}

		change(post("/api/v1/months"), "{\"month\": \"2027-01\"}");

		assertThat(onCall("2027-01-01", "2027-01-03")).hasSize(3).containsOnly("Bia");
		assertThat(onCall("2027-01-04", "2027-01-10")).containsOnly("Bia");
	}

	@Test
	void theOnCallChosenByHandSurvivesSeveralOrders() throws Exception {
		edit("2026-12-23", "WORK", "WORK", "WORK", id(bia), "").andExpect(status().isNoContent());
		edit("2026-12-24", "WORK", "WORK", "WORK", null, "").andExpect(status().isNoContent());
		putOnCall(bia, ana);
		putOnCall(ana, bia);
		assertThat(onCall("2026-12-22", "2026-12-25")).containsExactly("Ana", "Bia", null, "Ana");
	}

	@Test
	void addsAVacationAndRestoresTheStandard() throws Exception {
		change(post(PERIOD), period(ana, "VACATION", "2026-12-24", "2027-01-03"));

		assertThat(count("assignment where status = 'VACATION'")).isEqualTo(11);
		assertThat(statusOf(ana, "2026-12-23")).isEqualTo("WORK");
		assertThat(statusOf(ana, "2027-01-04")).isEqualTo("WORK");
		assertThat(statusOf(bia, "2026-12-28")).isEqualTo("WORK");
		log(employee).andExpect(jsonPath("$.entries[*].action").value(contains("VACATION_ADDED")))
			.andExpect(jsonPath("$.entries[0].items[*].firstDate")
				.value(contains("2026-12-24", "2026-12-25", "2026-12-28")))
			.andExpect(jsonPath("$.entries[0].items[*].oldValue").value(contains("WORK", "OFF", "WORK")));
		log(admin).andExpect(jsonPath("$.entries[*].action").value(contains("VACATION_ADDED", "VACATION_ADDED")));

		change(post(PERIOD), period(ana, "ABSENCE", "2026-12-28", "2026-12-28"));
		log(employee).andExpect(jsonPath("$.entries[0].action").value("ABSENCE_ADDED"));
		change(post(PERIOD), period(ana, "STANDARD", "2026-12-24", "2027-01-03"));
		assertThat(Stream.of("2026-12-24", "2026-12-25", "2026-12-26", "2026-12-28", "2027-01-01", "2027-01-03")
			.map(date -> statusOf(ana, date))).containsExactly("WORK", "OFF", "OFF", "WORK", "OFF", "OFF");
		log(employee).andExpect(jsonPath("$.entries[0].action").value("STANDARD_RESTORED"));

		int entries = count("change_log");
		change(post(PERIOD), period(ana, "STANDARD", "2026-12-24", "2027-01-03"));
		assertThat(count("change_log")).isEqualTo(entries);
	}

	@Test
	void aVacationCreatesTheMissingMonthsAsDrafts() throws Exception {
		change(post(PERIOD), period(ana, "VACATION", "2027-01-18", "2027-03-02"));

		assertThat(jdbc.queryForList("select status from schedule_month order by first_day", String.class))
			.containsExactly("PUBLISHED", "DRAFT", "DRAFT", "DRAFT");
		assertThat(count("schedule_day where date >= '2027-02-01'")).isEqualTo(28 + 31);
		assertThat(count("assignment where status = 'VACATION'")).isEqualTo(14 + 28 + 2);
		assertThat(statusOf(ana, "2027-03-03")).isEqualTo("WORK");
		assertThat(statusOf(bia, "2027-02-01")).isEqualTo("WORK");
		assertThat(onCall("2027-02-01", "2027-03-31")).doesNotContainNull();
		log(admin).andExpect(jsonPath("$.entries[*].action")
			.value(contains("VACATION_ADDED", "MONTH_CREATED", "MONTH_CREATED")));
		log(employee).andExpect(jsonPath("$.entries").value(empty()));
		mockMvc.perform(get("/api/v1/months/2027-02").cookie(employee)).andExpect(status().isNotFound());
	}

	@Test
	void aRefusedPeriodDoesNotCreateMonths() throws Exception {
		change(post("/api/v1/accounts/" + caio.getId() + "/deactivate"), "");
		mockMvc.perform(write(post(PERIOD), period(caio, "VACATION", "2027-02-01", "2027-02-10")).cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.employeeId").exists());
		mockMvc.perform(write(post(PERIOD), period(ana, "STANDARD", "2027-01-18", "2027-02-10")).cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.lastDate").value(containsString("31 de janeiro de 2027")));
		assertThat(count("schedule_month")).isEqualTo(2);
		assertThat(count("schedule_day where date >= '2027-02-01'")).isZero();
	}

	@Test
	void aPeriodSkipsTheDaysOutsideTheTeam() throws Exception {
		change(post("/api/v1/accounts/" + caio.getId() + "/deactivate"), "");

		change(post(PERIOD), period(caio, "ABSENCE", "2026-12-16", "2026-12-20"));
		assertThat(count("assignment where status = 'ABSENCE'")).isEqualTo(2);
		mockMvc.perform(write(post(PERIOD), period(caio, "ABSENCE", "2026-12-18", "2026-12-20")).cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.employeeId").exists());
	}

	@ParameterizedTest
	@CsvSource(nullValues = "null", value = { "null, 2026-12-20, firstDate", "2026-12-20, null, lastDate",
			"2026-12-20, 2026-12-19, lastDate", "2026-11-30, 2026-12-19, firstDate",
			"2026-12-20, 2028-01-01, lastDate", "2026-12-20, +999999999-12-31, lastDate" })
	void refusesAnInvalidPeriod(String first, String last, String field) throws Exception {
		mockMvc.perform(write(post(PERIOD), period(ana, "VACATION", first, last)).cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors." + field).exists());
		assertThat(count("assignment where status = 'VACATION'")).isZero();
	}

	@Test
	void aPeriodNeedsAPersonAndAStatus() throws Exception {
		String dates = "\"firstDate\": \"2026-12-20\", \"lastDate\": \"2026-12-21\"}";
		mockMvc.perform(write(post(PERIOD), "{\"status\": \"VACATION\", " + dates).cookie(admin))
			.andExpect(jsonPath("$.errors.employeeId").exists());
		mockMvc.perform(write(post(PERIOD), "{\"employeeId\": " + id(ana) + ", " + dates).cookie(admin))
			.andExpect(jsonPath("$.errors.status").exists());
		mockMvc.perform(write(post(PERIOD), period(ana, "WORK", "2026-12-20", "2026-12-21")).cookie(admin))
			.andExpect(status().isBadRequest());
		mockMvc.perform(write(post(PERIOD), period(ana, "VACATION", "2026-11-01", "2026-12-21")).cookie(admin))
			.andExpect(jsonPath("$.errors.firstDate")
				.value(containsString("entre 1 de dezembro de 2026 e 31 de dezembro de 2027")));
	}

	@Test
	void distributesSeveralSpecialDaysAtOnce() throws Exception {
		changeSpecialDays(special("2026-12-19", ana, "WORK", bia, "WORK"), special("2026-12-25", caio, "WORK"),
				special("2027-01-02", bia, "WORK")).andExpect(status().isNoContent());

		assertThat(count("assignment a join schedule_day d using (date) where a.status = 'WORK' and "
				+ "(extract(isodow from date) > 5 or date in ('2026-12-25', '2027-01-01'))")).isEqualTo(4);
		log(employee).andExpect(jsonPath("$.entries[*].action").value(contains("SPECIAL_DAYS_CHANGED")))
			.andExpect(jsonPath("$.entries[0].items[*].person").value(contains("Ana", "Bia", "Caio")))
			.andExpect(jsonPath("$.entries[0].items[*].firstDate")
				.value(contains("2026-12-19", "2026-12-19", "2026-12-25")))
			.andExpect(jsonPath("$.entries[0].items[0].oldValue").value("OFF"))
			.andExpect(jsonPath("$.entries[0].items[0].newValue").value("WORK"));
		// O que mudou no rascunho fica em outro registro, só para admins.
		log(admin).andExpect(jsonPath("$.entries.length()").value(2));

		int entries = count("change_log");
		int version = version("2026-12-19");
		changeSpecialDays(special("2026-12-19", ana, "WORK")).andExpect(status().isNoContent());
		assertThat(count("change_log")).isEqualTo(entries);
		assertThat(version("2026-12-19")).isEqualTo(version);
	}

	@Test
	void oneChangedDayRefusesAllOfThem() throws Exception {
		String stale = special("2026-12-20", bia, "WORK");
		edit("2026-12-20", "OFF", "OFF", "OFF", id(bia), "Janela às 22h").andExpect(status().isNoContent());

		changeSpecialDays(special("2026-12-19", ana, "WORK"), stale).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("DAY_CHANGED"));
		assertThat(statusOf(ana, "2026-12-19")).isEqualTo("OFF");

		// Deixou de ser feriado depois da consulta: é um conflito, e não um pedido inválido.
		change(post("/api/v1/holidays"), "{\"date\": \"2026-12-22\", \"name\": \"Recesso\"}");
		String holiday = special("2026-12-22", ana, "WORK");
		change(delete("/api/v1/holidays/2026-12-22"), "");
		changeSpecialDays(holiday).andExpect(status().isConflict());
	}

	@Test
	void refusesInvalidSpecialDays() throws Exception {
		change(post(PERIOD), period(caio, "VACATION", "2026-12-19", "2026-12-20"));
		String valid = special("2026-12-19", ana, "WORK");
		for (String[] days : new String[][] { {}, { "null" }, { valid, valid }, { "{\"version\": 1}" },
				{ valid, special("2026-12-22", ana, "OFF") }, { valid, special("2026-12-20", caio, "WORK") },
				{ valid, special("2026-12-20", ana, "VACATION") }, { special("2026-12-19", ana, "WORK", ana, "OFF") },
				{ valid, "{\"date\": \"2027-02-06\", \"version\": 0}" },
				{ valid, "{\"date\": \"+999999999-12-31\", \"version\": 0}" },
				{ valid, "{\"date\": \"2026-12-20\", \"version\": %d, \"assignments\": [null, {}]}"
					.formatted(version("2026-12-20")) } }) {
			changeSpecialDays(days).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.days").exists());
		}
		mockMvc.perform(write(patch("/api/v1/assignments"), "{}").cookie(admin)).andExpect(status().isBadRequest());
		assertThat(statusOf(ana, "2026-12-19")).isEqualTo("OFF");
		assertThat(statusOf(caio, "2026-12-20")).isEqualTo("VACATION");
	}

	private ResultActions changeSpecialDays(String... days) throws Exception {
		return mockMvc.perform(write(patch("/api/v1/assignments"), "{\"days\": [" + String.join(",", days) + "]}")
			.cookie(admin));
	}

	/** Mudança de um dia, com a versão atual. As pessoas vêm seguidas da situação. */
	private String special(String date, Object... peopleAndStatuses) {
		List<String> assignments = new ArrayList<>();
		for (int i = 0; i < peopleAndStatuses.length; i += 2) {
			assignments.add("{\"employeeId\": %d, \"status\": \"%s\"}".formatted(id((Account) peopleAndStatuses[i]),
					peopleAndStatuses[i + 1]));
		}
		return "{\"date\": \"%s\", \"version\": %d, \"assignments\": [%s]}".formatted(date, version(date),
				String.join(",", assignments));
	}

	@FunctionalInterface
	private interface Change {

		void run() throws Exception;

	}

	private ResultActions edit(String date, String anaStatus, String biaStatus, String caioStatus, Long onCall,
			String note) throws Exception {
		return mockMvc.perform(write(put("/api/v1/days/" + date),
				day(date, anaStatus, biaStatus, caioStatus, onCall, note)).cookie(admin));
	}

	/** Pedido com a versão atual do dia. */
	private String day(String date, String anaStatus, String biaStatus, String caioStatus, Long onCall, String note) {
		return """
				{"version": %d, "onCallEmployeeId": %d, "note": "%s", "assignments": [
				{"employeeId": %d, "status": "%s"}, {"employeeId": %d, "status": "%s"}, {"employeeId": %d, "status": "%s"}]}
				""".formatted(version(date), onCall, note, id(ana), anaStatus, id(bia), biaStatus, id(caio),
				caioStatus);
	}

	private static String period(Account account, String status, String first, String last) {
		return """
				{"employeeId": %d, "status": "%s", "firstDate": %s, "lastDate": %s}
				""".formatted(id(account), status, quoted(first), quoted(last));
	}

	private static String quoted(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private ResultActions show(Cookie session, String month) throws Exception {
		return mockMvc.perform(get("/api/v1/months/" + month).cookie(session)).andExpect(status().isOk());
	}

	private ResultActions log(Cookie session) throws Exception {
		return mockMvc.perform(get("/api/v1/change-log").cookie(session)).andExpect(status().isOk());
	}

	private void change(MockHttpServletRequestBuilder request, String body) throws Exception {
		mockMvc.perform(write(request, body).cookie(admin)).andExpect(status().is2xxSuccessful());
	}

	private void putOnCall(Account... order) throws Exception {
		String rotation = mockMvc.perform(get("/api/v1/on-call/rotation").cookie(admin))
			.andReturn()
			.getResponse()
			.getContentAsString();
		change(put("/api/v1/on-call/rotation"), """
				{"seenEmployeeIds": %s, "employeeIds": %s}
				""".formatted(JsonPath.read(rotation, "$.turns[*].employeeId").toString(),
				Arrays.stream(order).map(DayEditingTests::id).toList()));
	}

	private static Long id(Account account) {
		return account.getEmployee().getId();
	}

	private int version(String date) {
		return jdbc.queryForObject("select version from schedule_day where date = ?::date", Integer.class, date);
	}

	private String statusOf(Account account, String date) {
		return jdbc.queryForObject("select status from assignment where employee_id = ? and date = ?::date",
				String.class, id(account), date);
	}

	private List<String> onCall(String first, String last) {
		return jdbc.queryForList("select e.name from schedule_day d left join employee e on e.id = d.on_call_employee_id "
				+ "where d.date between ?::date and ?::date order by d.date", String.class, first, last);
	}

	private int count(String source) {
		return jdbc.queryForObject("select count(*) from " + source, Integer.class);
	}

}
