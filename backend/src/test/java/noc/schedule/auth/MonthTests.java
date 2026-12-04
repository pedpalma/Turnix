package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class MonthTests extends AuthTestSupport {

	private static final String MONTHS = "/api/v1/months";

	private Cookie admin;

	private Account ana;

	private Account bia;

	@BeforeEach
	void enterAsAdmin() throws Exception {
		createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		jdbc.update("update employee set start_date = '2026-01-01'");
		// Quinta-feira.
		goTo("2026-12-17");
	}

	@Test
	void onlyAdminsCreateAndPublish() throws Exception {
		Cookie employee = sessionOf("ana.lima");
		for (MockHttpServletRequestBuilder request : List.of(write(post(MONTHS), "{\"month\": \"2026-12\"}"),
				write(post(MONTHS + "/2026-12/publish"), ""))) {
			mockMvc.perform(request).andExpect(status().isUnauthorized());
			mockMvc.perform(request.cookie(employee)).andExpect(status().isForbidden());
		}
		mockMvc.perform(get(MONTHS)).andExpect(status().isUnauthorized());
	}

	@Test
	void employeesOnlySeePublishedMonths() throws Exception {
		create("2026-12");
		create("2027-01");
		Cookie employee = sessionOf("ana.lima");
		list(employee).andExpect(jsonPath("$.months").value(empty()));

		publish("2026-12").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PUBLISHED"));

		list(employee).andExpect(jsonPath("$.months[*].month").value(contains("2026-12")))
			.andExpect(jsonPath("$.creatable").value(empty()));
		list(admin).andExpect(jsonPath("$.months[*].month").value(contains("2026-12", "2027-01")))
			.andExpect(jsonPath("$.months[*].status").value(contains("PUBLISHED", "DRAFT")))
			.andExpect(jsonPath("$.creatable").value(contains("2027-02")));
	}

	@Test
	void showsTheWholeMonth() throws Exception {
		addHoliday("2027-01-20");
		putOnCall(ana, bia);
		create("2026-12");
		create("2027-01");
		setStatus(bia, "2027-01-04", "VACATION");
		setStatus(ana, "2027-01-05", "ABSENCE");

		show(admin, "2027-01").andExpect(status().isOk())
			.andExpect(jsonPath("$.month").value("2027-01"))
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.people[*].name").value(contains("Ana", "Bia")))
			.andExpect(jsonPath("$.days.length()").value(31))
			.andExpect(jsonPath("$.days[0].date").value("2027-01-01"))
			.andExpect(jsonPath("$.days[0].holiday").value("Ano Novo"))
			.andExpect(jsonPath("$.days[0].onCallEmployeeId").value(id(bia)))
			.andExpect(jsonPath("$.days[0].assignments[*].status").value(contains("OFF", "OFF")))
			.andExpect(jsonPath("$.days[3].holiday").isEmpty())
			.andExpect(jsonPath("$.days[3].onCallEmployeeId").value(id(ana)))
			.andExpect(jsonPath("$.days[3].assignments[0].employeeId").value(id(ana)))
			.andExpect(jsonPath("$.days[3].assignments[*].status").value(contains("WORK", "VACATION")))
			.andExpect(jsonPath("$.days[4].assignments[*].status").value(contains("ABSENCE", "WORK")))
			.andExpect(jsonPath("$.days[19].holiday").value("Recesso"))
			.andExpect(jsonPath("$.days[30].date").value("2027-01-31"));
	}

	@Test
	void theMonthOnlyListsWhoIsInIt() throws Exception {
		create("2026-12");
		create("2027-01");
		goTo("2026-12-22");
		change(ana, "deactivate").andExpect(status().isOk());

		show(admin, "2026-12").andExpect(jsonPath("$.people[*].name").value(contains("Ana", "Bia")))
			.andExpect(jsonPath("$.days[21].assignments.length()").value(2))
			.andExpect(jsonPath("$.days[22].assignments.length()").value(1))
			.andExpect(jsonPath("$.days[22].onCallEmployeeId").isEmpty());
		show(admin, "2027-01").andExpect(jsonPath("$.people[*].name").value(contains("Bia")));
	}

	@Test
	void aDraftLooksLikeAMonthThatDoesNotExist() throws Exception {
		create("2026-12");
		Cookie employee = sessionOf("ana.lima");
		String missing = show(employee, "2027-05").andExpect(status().isNotFound())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String draft = show(employee, "2026-12").andExpect(status().isNotFound())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(draft.replace("2026-12", "2027-05")).isEqualTo(missing);

		publish("2026-12");
		show(employee, "2026-12").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PUBLISHED"));
		show(admin, "2027-05").andExpect(status().isNotFound());
		show(admin, "+999999999-12").andExpect(status().isNotFound());
		show(admin, "abc").andExpect(status().isBadRequest());
	}

	@Test
	void theMonthNeedsACompleteAccess() throws Exception {
		create("2026-12");
		publish("2026-12");
		createFirstAccessEmployee("davi.luz", "Davi");

		mockMvc.perform(get(MONTHS + "/2026-12")).andExpect(status().isUnauthorized());
		show(sessionOf("davi.luz"), "2026-12").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
	}

	@Test
	void theFirstMonthIsTheCurrentOrTheNextOne() throws Exception {
		list(admin).andExpect(jsonPath("$.creatable").value(contains("2026-12", "2027-01")));
		create("2027-02").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MONTH_OUT_OF_ORDER"));
		create("2026-11").andExpect(status().isConflict());

		create("2027-01").andExpect(status().isCreated())
			.andExpect(jsonPath("$.month").value("2027-01"))
			.andExpect(jsonPath("$.status").value("DRAFT"));
		create("2027-01").andExpect(status().isConflict());
		create("2026-12").andExpect(status().isConflict());
		create("2027-03").andExpect(status().isConflict());
		create("2027-02").andExpect(status().isCreated());
	}

	@Test
	void monthsGoUpToTheEndOfNextYear() throws Exception {
		create("2026-12");
		for (int month = 1; month <= 12; month++) {
			create("2027-%02d".formatted(month)).andExpect(status().isCreated());
		}
		list(admin).andExpect(jsonPath("$.creatable").value(empty()));
		create("2028-01").andExpect(status().isConflict());
		assertThat(count("schedule_day")).isEqualTo(31 + 365);
	}

	@ParameterizedTest
	@ValueSource(strings = { "{}", "{\"month\": null}", "{\"month\": \"2026-13\"}", "{\"month\": \"abc\"}" })
	void refusesAnInvalidMonth(String body) throws Exception {
		mockMvc.perform(write(post(MONTHS), body).cookie(admin)).andExpect(status().isBadRequest());
		assertThat(count("schedule_month")).isZero();
	}

	@Test
	void publishesInOrderAndOnlyOnce() throws Exception {
		create("2026-12");
		create("2027-01");
		publish("2027-01").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("MONTH_OUT_OF_ORDER"))
			.andExpect(jsonPath("$.detail").value("Publique dezembro de 2026 antes."));
		publish("2027-02").andExpect(status().isNotFound());
		publish("abc").andExpect(status().isBadRequest());

		publish("2026-12").andExpect(status().isOk());
		Object publishedAt = publishedAt("2026-12-01");
		goTo("2026-12-18");
		publish("2026-12").andExpect(status().isOk());
		assertThat(publishedAt("2026-12-01")).isEqualTo(publishedAt);
		publish("2027-01").andExpect(status().isOk());
	}

	@Test
	void startsWithWorkOnWeekdaysAndDaysOffOnWeekendsAndHolidays() throws Exception {
		addHoliday("2027-01-20");
		create("2027-01");

		assertThat(count("schedule_day")).isEqualTo(31);
		assertThat(count("assignment")).isEqualTo(62);
		// Ano Novo na sexta, fins de semana e o feriado adicionado.
		assertThat(dates(ana, "OFF")).containsExactly("2027-01-01", "2027-01-02", "2027-01-03", "2027-01-09",
				"2027-01-10", "2027-01-16", "2027-01-17", "2027-01-20", "2027-01-23", "2027-01-24", "2027-01-30",
				"2027-01-31");
		assertThat(dates(ana, "WORK")).hasSize(19);
	}

	@Test
	void theOnCallWeekContinuesAcrossMonths() throws Exception {
		putOnCall(ana, bia);
		create("2026-12");
		create("2027-01");

		// Antes da primeira semana, a sequência é contada para trás.
		assertThat(onCall("2026-12-14", "2026-12-20")).containsOnly("Bia");
		assertThat(onCall("2026-12-21", "2026-12-27")).containsOnly("Ana");
		assertThat(onCall("2026-12-28", "2027-01-03")).hasSize(7).containsOnly("Bia");
		assertThat(onCall("2027-01-04", "2027-01-10")).containsOnly("Ana");
		assertThat(onCall("2027-01-25", "2027-01-31")).containsOnly("Bia");
	}

	@Test
	void daysStayWithoutOnCallUntilThereIsAnOrder() throws Exception {
		create("2026-12");
		assertThat(count("schedule_day where on_call_employee_id is not null")).isZero();

		putOnCall(ana);

		assertThat(count("schedule_day where on_call_employee_id is null")).isEqualTo(20);
		assertThat(onCall("2026-12-21", "2026-12-31")).hasSize(11).containsOnly("Ana");
	}

	@Test
	void aNewOrderKeepsTheWeeksThatAlreadyStarted() throws Exception {
		putOnCall(ana, bia);
		create("2026-12");
		goTo("2026-12-29");
		// Bia está na semana de 28 de dezembro, que termina em janeiro.
		putOnCall(bia, ana);

		assertThat(onCall("2026-12-21", "2026-12-27")).containsOnly("Ana");
		assertThat(onCall("2026-12-28", "2026-12-31")).containsOnly("Bia");
		create("2027-01");
		assertThat(onCall("2027-01-01", "2027-01-03")).hasSize(3).containsOnly("Bia");
		assertThat(onCall("2027-01-04", "2027-01-10")).containsOnly("Bia");
		assertThat(onCall("2027-01-11", "2027-01-17")).containsOnly("Ana");
	}

	@Test
	void aWeekThatStartedWithoutOnCallStaysWithoutItInTheNextMonth() throws Exception {
		create("2026-12");
		goTo("2026-12-29");
		putOnCall(ana);
		create("2027-01");

		assertThat(onCall("2026-12-28", "2027-01-03")).hasSize(7).containsOnlyNulls();
		assertThat(onCall("2027-01-04", "2027-01-31")).containsOnly("Ana");
	}

	@Test
	void aWeekInterruptedByWhoLeftStaysWithoutOnCallInTheNextMonth() throws Exception {
		putOnCall(ana, bia);
		create("2026-12");
		goTo("2026-12-29");
		change(bia, "deactivate").andExpect(status().isOk());
		goTo("2026-12-30");
		change(bia, "reactivate").andExpect(status().isOk());
		create("2027-01");

		assertThat(onCall("2026-12-28", "2026-12-29")).containsOnly("Bia");
		assertThat(onCall("2026-12-30", "2027-01-03")).hasSize(5).containsOnlyNulls();
		assertThat(onCall("2027-01-04", "2027-01-10")).containsOnly("Ana");
	}

	@Test
	void aHolidayOnAWeekdayTurnsWorkIntoDayOff() throws Exception {
		create("2026-12");
		setStatus(bia, "2026-12-22", "VACATION");

		addHoliday("2026-12-22").andExpect(status().isCreated());
		assertThat(statusOf(ana, "2026-12-22")).isEqualTo("OFF");
		assertThat(statusOf(bia, "2026-12-22")).isEqualTo("VACATION");
		assertThat(statusOf(ana, "2026-12-23")).isEqualTo("WORK");

		removeHoliday("2026-12-22").andExpect(status().isNoContent());
		assertThat(statusOf(ana, "2026-12-22")).isEqualTo("WORK");
		assertThat(statusOf(bia, "2026-12-22")).isEqualTo("VACATION");
	}

	@Test
	void aHolidayOnAWeekendKeepsWhoWorks() throws Exception {
		create("2026-12");
		setStatus(ana, "2026-12-19", "WORK");

		addHoliday("2026-12-19").andExpect(status().isCreated());
		assertThat(statusOf(ana, "2026-12-19")).isEqualTo("WORK");
		assertThat(statusOf(bia, "2026-12-19")).isEqualTo("OFF");

		removeHoliday("2026-12-19").andExpect(status().isNoContent());
		assertThat(statusOf(ana, "2026-12-19")).isEqualTo("WORK");
		assertThat(statusOf(bia, "2026-12-19")).isEqualTo("OFF");
	}

	@Test
	void whoLeavesKeepsThePastAndLeavesTheSchedule() throws Exception {
		putOnCall(ana, bia);
		create("2026-12");
		goTo("2026-12-22");

		change(ana, "deactivate").andExpect(status().isOk());

		assertThat(count("assignment where employee_id = " + id(ana))).isEqualTo(22);
		assertThat(count("assignment where employee_id = " + id(bia))).isEqualTo(31);
		assertThat(onCall("2026-12-21", "2026-12-22")).containsOnly("Ana");
		assertThat(onCall("2026-12-23", "2026-12-27")).hasSize(5).containsOnlyNulls();
		assertThat(onCall("2026-12-28", "2026-12-31")).containsOnly("Bia");
	}

	@Test
	void whoCannotLeaveStaysInTheSchedule() throws Exception {
		putOnCall(ana);
		create("2026-12");

		change(ana, "deactivate").andExpect(status().isConflict());

		assertThat(count("assignment where employee_id = " + id(ana))).isEqualTo(31);
		assertThat(onCall("2026-12-21", "2026-12-31")).containsOnly("Ana");
	}

	@Test
	void whoComesBackReturnsWithoutFillingTheAbsence() throws Exception {
		create("2026-12");
		change(ana, "deactivate");
		setStatus(bia, "2026-12-26", "WORK");
		goTo("2026-12-21");

		change(ana, "reactivate").andExpect(status().isOk());

		assertThat(count("assignment where date between '2026-12-18' and '2026-12-20' and employee_id = " + id(ana)))
			.isZero();
		assertThat(count("assignment where date >= '2026-12-21' and employee_id = " + id(ana))).isEqualTo(11);
		assertThat(statusOf(ana, "2026-12-25")).isEqualTo("OFF");
		assertThat(statusOf(bia, "2026-12-26")).isEqualTo("WORK");
	}

	@Test
	void whoJoinsEntersTheExistingMonthsFromToday() throws Exception {
		create("2026-12");
		create("2027-01");

		mockMvc.perform(write(post("/api/v1/accounts"), """
				{"role": "EMPLOYEE", "username": "davi.luz", "name": "Davi"}
				""").cookie(admin)).andExpect(status().isCreated());

		assertThat(count("assignment a join employee e on e.id = a.employee_id where e.name = 'Davi'"))
			.isEqualTo(15 + 31);
	}

	@Test
	void simultaneousCreationsMakeOneMonth() throws Exception {
		var start = new CyclicBarrier(2);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var results = Stream.of(1, 2).map(attempt -> executor.submit(() -> {
				start.await();
				return create("2026-12").andReturn().getResponse().getStatus();
			})).toList();
			assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(201, 409);
		}
		assertThat(count("assignment")).isEqualTo(62);
	}

	private ResultActions list(Cookie session) throws Exception {
		return mockMvc.perform(get(MONTHS).cookie(session)).andExpect(status().isOk());
	}

	private ResultActions show(Cookie session, String month) throws Exception {
		return mockMvc.perform(get(MONTHS + "/" + month).cookie(session));
	}

	private ResultActions create(String month) throws Exception {
		return mockMvc.perform(write(post(MONTHS), "{\"month\": \"" + month + "\"}").cookie(admin));
	}

	private ResultActions publish(String month) throws Exception {
		return mockMvc.perform(write(post(MONTHS + "/" + month + "/publish"), "").cookie(admin));
	}

	private ResultActions addHoliday(String date) throws Exception {
		return mockMvc.perform(write(post("/api/v1/holidays"), """
				{"date": "%s", "name": "Recesso"}
				""".formatted(date)).cookie(admin));
	}

	private ResultActions removeHoliday(String date) throws Exception {
		return mockMvc.perform(write(delete("/api/v1/holidays/" + date), "").cookie(admin));
	}

	private ResultActions change(Account account, String action) throws Exception {
		return mockMvc
			.perform(write(post("/api/v1/accounts/" + account.getId() + "/" + action), "").cookie(admin));
	}

	private void putOnCall(Account... order) throws Exception {
		String rotation = mockMvc.perform(get("/api/v1/on-call/rotation").cookie(admin))
			.andReturn()
			.getResponse()
			.getContentAsString();
		mockMvc.perform(write(put("/api/v1/on-call/rotation"), """
				{"seenEmployeeIds": %s, "employeeIds": %s}
				""".formatted(JsonPath.read(rotation, "$.turns[*].employeeId").toString(),
				Arrays.stream(order).map(MonthTests::id).toList())).cookie(admin))
			.andExpect(status().isOk());
	}

	private void goTo(String date) throws Exception {
		clock.set(Instant.parse(date + "T15:00:00Z"));
		admin = sessionOf("admin");
	}

	private static Long id(Account account) {
		return account.getEmployee().getId();
	}

	private void setStatus(Account account, String date, String status) {
		assertThat(jdbc.update("update assignment set status = ? where employee_id = ? and date = ?::date", status,
				id(account), date))
			.isOne();
	}

	private String statusOf(Account account, String date) {
		return jdbc.queryForObject("select status from assignment where employee_id = ? and date = ?::date",
				String.class, id(account), date);
	}

	private List<String> dates(Account account, String status) {
		return jdbc.queryForList(
				"select date::text from assignment where employee_id = ? and status = ? order by date", String.class,
				id(account), status);
	}

	private List<String> onCall(String first, String last) {
		return jdbc.queryForList("select e.name from schedule_day d left join employee e on e.id = d.on_call_employee_id "
				+ "where d.date between ?::date and ?::date order by d.date", String.class, first, last);
	}

	private Object publishedAt(String firstDay) {
		return jdbc.queryForObject("select published_at::text from schedule_month where first_day = ?::date",
				String.class, firstDay);
	}

	private int count(String source) {
		return jdbc.queryForObject("select count(*) from " + source, Integer.class);
	}

}
