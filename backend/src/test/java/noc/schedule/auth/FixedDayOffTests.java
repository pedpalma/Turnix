package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class FixedDayOffTests extends AuthTestSupport {

	private static final String RULES = "/api/v1/schedule-rules";

	private Cookie admin;

	private Cookie employee;

	private Account adminAccount;

	private Account ana;

	private Account bia;

	/** Dezembro publicado e janeiro em rascunho, com a folga fixa desligada. Hoje é quinta, 17 de dezembro. */
	@BeforeEach
	void prepareTwoMonths() throws Exception {
		adminAccount = createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		jdbc.update("update employee set start_date = '2026-01-01'");
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		admin = sessionOf("admin");
		employee = sessionOf("bia.reis");
		change(post("/api/v1/months"), "{\"month\": \"2026-12\"}");
		change(post("/api/v1/months"), "{\"month\": \"2027-01\"}");
		change(post("/api/v1/months/2026-12/publish"), "");
		jdbc.execute("truncate change_log, change_log_item");
	}

	@Test
	void onlyAdminsSeeAndChangeTheRules() throws Exception {
		for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] { get(RULES),
				write(put(RULES), "{\"fixedDaysOff\": true}") }) {
			mockMvc.perform(request).andExpect(status().isUnauthorized());
			mockMvc.perform(request.cookie(employee)).andExpect(status().isForbidden());
		}
		mockMvc.perform(get(RULES).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fixedDaysOff").value(false));
		mockMvc.perform(write(put(RULES), "{}").cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.fixedDaysOff").exists());
	}

	@Test
	void turningOnChangesOnlyTheDraftsFromToday() throws Exception {
		setFixedDay(ana, "TUESDAY").andExpect(jsonPath("$.fixedDayOff").value("TUESDAY"));
		assertThat(statusOf(ana, "2027-01-05")).isEqualTo("WORK");

		setRule(true).andExpect(jsonPath("$.fixedDaysOff").value(true));
		assertThat(statusOf(ana, "2027-01-05")).isEqualTo("OFF");
		assertThat(statusOf(ana, "2027-01-26")).isEqualTo("OFF");
		assertThat(statusOf(ana, "2027-01-07")).isEqualTo("WORK");
		assertThat(statusOf(bia, "2027-01-05")).isEqualTo("WORK");
		// Dezembro já foi publicado.
		assertThat(statusOf(ana, "2026-12-22")).isEqualTo("WORK");

		log(employee).andExpect(jsonPath("$.entries").value(empty()));
		log(admin).andExpect(jsonPath("$.entries[0].action").value("FIXED_DAYS_OFF_CHANGED"))
			.andExpect(jsonPath("$.entries[0].items[?(@.field == 'FIXED_DAYS_OFF')].newValue").value(contains("true")))
			.andExpect(jsonPath("$.entries[0].items[?(@.field == 'STATUS')]").isNotEmpty());

		setRule(false);
		assertThat(statusOf(ana, "2027-01-05")).isEqualTo("WORK");
	}

	@Test
	void movingTheDayKeepsWhatWasChangedByHand() throws Exception {
		setRule(true);
		setFixedDay(ana, "TUESDAY");
		assertThat(statusOf(ana, "2027-01-05")).isEqualTo("OFF");
		change(post("/api/v1/assignments/period"), period(ana, "VACATION", "2027-01-11", "2027-01-15"));
		// Folga no dia que vai deixar de ser o fixo, mudada à mão para trabalho.
		changeStatus(ana, "2027-01-19", "WORK");

		setFixedDay(ana, "THURSDAY").andExpect(jsonPath("$.fixedDayOff").value("THURSDAY"));
		assertThat(statusOf(ana, "2027-01-05")).isEqualTo("WORK");
		assertThat(statusOf(ana, "2027-01-07")).isEqualTo("OFF");
		assertThat(statusOf(ana, "2027-01-12")).isEqualTo("VACATION");
		assertThat(statusOf(ana, "2027-01-14")).isEqualTo("VACATION");
		assertThat(statusOf(ana, "2027-01-19")).isEqualTo("WORK");
		assertThat(statusOf(ana, "2027-01-21")).isEqualTo("OFF");
		assertThat(statusOf(ana, "2026-12-24")).isEqualTo("WORK");

		log(admin).andExpect(jsonPath("$.entries[0].action").value("ACCOUNT_UPDATED"))
			.andExpect(jsonPath("$.entries[0].items[?(@.field == 'FIXED_DAY_OFF')].oldValue").value(contains("TUESDAY")))
			.andExpect(jsonPath("$.entries[0].items[?(@.field == 'FIXED_DAY_OFF')].newValue").value(contains("THURSDAY")));

		setFixedDay(ana, null).andExpect(jsonPath("$.fixedDayOff").value(nullValue()));
		assertThat(statusOf(ana, "2027-01-07")).isEqualTo("WORK");
	}

	@Test
	void newMonthsAndPeopleComeWithTheFixedDay() throws Exception {
		setRule(true);
		setFixedDay(ana, "WEDNESDAY");
		change(post("/api/v1/holidays"), "{\"date\": \"2027-02-10\", \"name\": \"Feriado municipal\"}");
		change(post("/api/v1/months"), "{\"month\": \"2027-02\"}");
		assertThat(statusOf(ana, "2027-02-03")).isEqualTo("OFF");
		assertThat(statusOf(bia, "2027-02-03")).isEqualTo("WORK");
		assertThat(statusOf(ana, "2027-02-06")).isEqualTo("OFF");

		// O feriado no dia fixo sai, e a folga fixa continua.
		mockMvc.perform(delete("/api/v1/holidays/2027-02-10").header("Origin", ORIGIN).cookie(admin))
			.andExpect(status().isNoContent());
		assertThat(statusOf(ana, "2027-02-10")).isEqualTo("OFF");
		assertThat(statusOf(bia, "2027-02-10")).isEqualTo("WORK");

		String created = mockMvc.perform(write(post("/api/v1/accounts"), """
				{"role": "EMPLOYEE", "username": "caio.luz", "name": "Caio", "fixedDayOff": "FRIDAY"}
				""").cookie(admin))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.account.fixedDayOff").value("FRIDAY"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(created).isNotEmpty();
		Long caio = jdbc.queryForObject("select id from employee where name = 'Caio'", Long.class);
		assertThat(jdbc.queryForObject("select status from assignment where employee_id = ? and date = '2027-02-05'",
				String.class, caio))
			.isEqualTo("OFF");
		assertThat(jdbc.queryForObject("select status from assignment where employee_id = ? and date = '2026-12-18'",
				String.class, caio))
			.isEqualTo("OFF");
	}

	@Test
	void backToStandardKeepsTheFixedDayOff() throws Exception {
		setRule(true);
		setFixedDay(ana, "TUESDAY");
		change(post("/api/v1/assignments/period"), period(ana, "VACATION", "2027-01-04", "2027-01-10"));
		assertThat(statusOf(ana, "2027-01-05")).isEqualTo("VACATION");
		change(post("/api/v1/assignments/period"), period(ana, "STANDARD", "2027-01-04", "2027-01-10"));
		assertThat(statusOf(ana, "2027-01-04")).isEqualTo("WORK");
		assertThat(statusOf(ana, "2027-01-05")).isEqualTo("OFF");
		assertThat(statusOf(ana, "2027-01-09")).isEqualTo("OFF");
	}

	@Test
	void refusesDaysThatAreNotWeekdays() throws Exception {
		for (String day : new String[] { "\"SATURDAY\"", "\"SUNDAY\"", "\"QUARTA\"" }) {
			mockMvc.perform(write(put("/api/v1/accounts/" + ana.getId()), """
					{"username": "ana.lima", "name": "Ana", "fixedDayOff": %s}
					""".formatted(day)).cookie(admin))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.fixedDayOff").value("Escolha um dia de segunda a sexta."));
		}
		mockMvc.perform(write(put("/api/v1/accounts/" + adminAccount.getId()), """
				{"username": "admin", "name": null, "fixedDayOff": "MONDAY"}
				""").cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.fixedDayOff").exists());
	}

	@Test
	void theMonthShowsTheFixedDayOnlyWhileTheRuleIsOn() throws Exception {
		setFixedDay(ana, "TUESDAY");
		mockMvc.perform(get("/api/v1/accounts").cookie(admin))
			.andExpect(jsonPath("$[?(@.username == 'ana.lima')].fixedDayOff").value(contains("TUESDAY")));
		show(employee, "2026-12").andExpect(jsonPath("$.people[*].fixedDayOff").value(contains(null, null)));
		setRule(true);
		show(employee, "2026-12").andExpect(jsonPath("$.people[*].fixedDayOff").value(contains("TUESDAY", null)));
	}

	@Test
	void theHomePageWarnsAboutWeeksWithoutTheWeekdayOff() throws Exception {
		setFixedDay(ana, "TUESDAY");
		setRule(true);
		// Dezembro foi publicado antes: Ana trabalha em todas as terças. A semana de hoje conta inteira; a de 28 de
		// dezembro não, porque janeiro ainda é rascunho. Folga no feriado de 25 de dezembro não substitui a folga fixa.
		dashboard().andExpect(jsonPath("$.warnings[?(@.kind == 'NO_WEEKDAY_OFF')].firstDate")
			.value(contains("2026-12-14", "2026-12-21")))
			.andExpect(jsonPath("$.warnings[?(@.kind == 'NO_WEEKDAY_OFF')].lastDate")
				.value(contains("2026-12-18", "2026-12-25")))
			.andExpect(jsonPath("$.warnings[?(@.kind == 'NO_WEEKDAY_OFF')].employeeId").value(contains(
					ana.getEmployee().getId().intValue(), ana.getEmployee().getId().intValue())));

		// Folga em outro dia da semana resolve; férias também.
		changeStatus(ana, "2026-12-18", "OFF");
		change(post("/api/v1/assignments/period"), period(ana, "VACATION", "2026-12-23", "2026-12-23"));
		dashboard().andExpect(jsonPath("$.warnings[?(@.kind == 'NO_WEEKDAY_OFF')]").value(empty()));

		setRule(false);
		changeStatus(ana, "2026-12-18", "WORK");
		dashboard().andExpect(jsonPath("$.warnings[?(@.kind == 'NO_WEEKDAY_OFF')]").value(empty()));
	}

	@Test
	void aHolidayOnTheFixedDayStillWarns() throws Exception {
		setFixedDay(ana, "FRIDAY");
		setRule(true);
		change(post("/api/v1/months"), "{\"month\": \"2027-02\"}");
		change(post("/api/v1/months/2027-01/publish"), "");
		change(post("/api/v1/months/2027-02/publish"), "");
		// Ano Novo cai na sexta, 1º de janeiro: a semana fica sem a folga fixa, e o admin decide se compensa.
		dashboard().andExpect(jsonPath("$.warnings[?(@.kind == 'NO_WEEKDAY_OFF')].firstDate")
			.value(contains("2026-12-14", "2026-12-21", "2026-12-28")));
		assertThat(statusOf(ana, "2027-01-08")).isEqualTo("OFF");
	}

	@Test
	void aFinishedWeekIsNotShown() throws Exception {
		setFixedDay(ana, "TUESDAY");
		setRule(true);
		// Sábado.
		clock.set(Instant.parse("2026-12-19T15:00:00Z"));
		// A sessão termina depois de uma hora sem uso.
		admin = sessionOf("admin");
		dashboard().andExpect(jsonPath("$.warnings[?(@.kind == 'NO_WEEKDAY_OFF')].firstDate")
			.value(contains("2026-12-21")));
	}

	private ResultActions dashboard() throws Exception {
		return mockMvc.perform(get("/api/v1/dashboard").cookie(admin)).andExpect(status().isOk());
	}

	private ResultActions setRule(boolean enabled) throws Exception {
		return mockMvc.perform(write(put(RULES), "{\"fixedDaysOff\": %s}".formatted(enabled)).cookie(admin))
			.andExpect(status().isOk());
	}

	private ResultActions setFixedDay(Account account, String day) throws Exception {
		return mockMvc.perform(write(put("/api/v1/accounts/" + account.getId()), """
				{"username": "%s", "name": "%s", "fixedDayOff": %s}
				""".formatted(account.getUsername(), account.getEmployee().getName(),
				day == null ? "null" : "\"" + day + "\"")).cookie(admin))
			.andExpect(status().isOk());
	}

	/** Muda a situação de uma pessoa em um dia, pela edição do dia, sem mudar o resto. */
	private void changeStatus(Account account, String date, String status) throws Exception {
		Account other = account == ana ? bia : ana;
		Integer version = jdbc.queryForObject("select version from schedule_day where date = ?::date", Integer.class,
				date);
		Long onCall = jdbc.queryForObject("select on_call_employee_id from schedule_day where date = ?::date",
				Long.class, date);
		change(put("/api/v1/days/" + date), """
				{"version": %d, "onCallEmployeeId": %s, "note": "", "assignments": [
				{"employeeId": %d, "status": "%s"}, {"employeeId": %d, "status": "%s"}]}
				""".formatted(version, onCall, account.getEmployee().getId(), status, other.getEmployee().getId(),
				statusOf(other, date)));
	}

	private static String period(Account account, String status, String first, String last) {
		return """
				{"employeeId": %d, "status": "%s", "firstDate": "%s", "lastDate": "%s"}
				""".formatted(account.getEmployee().getId(), status, first, last);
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

	private String statusOf(Account account, String date) {
		return jdbc.queryForObject("select status from assignment where employee_id = ? and date = ?::date",
				String.class, account.getEmployee().getId(), date);
	}

}
