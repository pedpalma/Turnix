package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import noc.schedule.account.Account;
import noc.schedule.account.AdminAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class ChangeLogTests extends AuthTestSupport {

	private static final String CHANGE_LOG = "/api/v1/change-log";

	@Autowired
	private AdminAccountService adminAccounts;

	private Account adminAccount;

	private Account ana;

	private Account bia;

	private Cookie admin;

	private Cookie employee;

	/** Dezembro publicado, janeiro em rascunho e o histórico vazio. */
	@BeforeEach
	void prepareTwoMonths() throws Exception {
		adminAccount = createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		jdbc.update("update employee set start_date = '2026-01-01'");
		// Quinta-feira.
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		admin = sessionOf("admin");
		employee = sessionOf("bia.reis");
		change(post("/api/v1/months"), "{\"month\": \"2026-12\"}");
		change(post("/api/v1/months"), "{\"month\": \"2027-01\"}");
		change(post("/api/v1/months/2026-12/publish"), "");
		clearLog();
	}

	@Test
	void needsACompleteAccess() throws Exception {
		createFirstAccessEmployee("davi.luz", "Davi");
		mockMvc.perform(get(CHANGE_LOG)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(CHANGE_LOG).cookie(sessionOf("davi.luz"))).andExpect(status().isForbidden());
		show(employee).andExpect(jsonPath("$.entries").value(empty()))
			.andExpect(jsonPath("$.authors").value(empty()))
			.andExpect(jsonPath("$.hasMore").value(false));
	}

	@Test
	void nobodyChangesTheLogThroughTheApi() throws Exception {
		for (MockHttpServletRequestBuilder request : List.of(post(CHANGE_LOG), put(CHANGE_LOG), delete(CHANGE_LOG))) {
			mockMvc.perform(write(request, "{}").cookie(admin)).andExpect(status().isMethodNotAllowed());
		}
	}

	@Test
	void recordsWhoWhenAndWhatChanged() throws Exception {
		addHoliday("2026-12-22");

		show(employee).andExpect(jsonPath("$.entries.length()").value(1))
			.andExpect(jsonPath("$.entries[0].createdAt").value("2026-12-17T15:00:00Z"))
			.andExpect(jsonPath("$.entries[0].author.id").value(adminAccount.getId()))
			.andExpect(jsonPath("$.entries[0].author.name").value("admin"))
			.andExpect(jsonPath("$.entries[0].action").value("HOLIDAY_ADDED"))
			.andExpect(jsonPath("$.entries[0].target").value(nullValue()))
			.andExpect(jsonPath("$.entries[0].items[*].field").value(contains("HOLIDAY", "STATUS", "STATUS")))
			.andExpect(jsonPath("$.entries[0].items[0].oldValue").value(nullValue()))
			.andExpect(jsonPath("$.entries[0].items[0].newValue").value("Recesso"))
			.andExpect(jsonPath("$.entries[0].items[1].person").value("Ana"))
			.andExpect(jsonPath("$.entries[0].items[2].person").value("Bia"))
			.andExpect(jsonPath("$.entries[0].items[2].firstDate").value("2026-12-22"))
			.andExpect(jsonPath("$.entries[0].items[2].lastDate").value("2026-12-22"))
			.andExpect(jsonPath("$.entries[0].items[2].oldValue").value("WORK"))
			.andExpect(jsonPath("$.entries[0].items[2].newValue").value("OFF"));

		change(delete("/api/v1/holidays/2026-12-22"), "");
		show(employee).andExpect(jsonPath("$.entries[*].action").value(contains("HOLIDAY_REMOVED", "HOLIDAY_ADDED")))
			.andExpect(jsonPath("$.entries[0].items[0].oldValue").value("Recesso"))
			.andExpect(jsonPath("$.entries[0].items[1].newValue").value("WORK"));
	}

	@Test
	void refusedChangesAreNotRecorded() throws Exception {
		mockMvc.perform(write(post("/api/v1/holidays"), "{\"date\": \"2026-12-25\", \"name\": \"Recesso\"}").cookie(admin))
			.andExpect(status().isBadRequest());
		putOnCall(ana);
		clearLog();
		mockMvc.perform(write(post("/api/v1/accounts/" + ana.getId() + "/deactivate"), "").cookie(admin))
			.andExpect(status().isConflict());
		show(admin).andExpect(jsonPath("$.entries").value(empty()));
	}

	@Test
	void publishingDoesNotRevealWhatWasDoneInTheDraft() throws Exception {
		addHoliday("2027-01-20");
		show(employee).andExpect(jsonPath("$.entries").value(empty())).andExpect(jsonPath("$.authors").value(empty()));
		show(admin).andExpect(jsonPath("$.entries[*].action").value(contains("HOLIDAY_ADDED")));

		change(post("/api/v1/months/2027-01/publish"), "");
		change(post("/api/v1/months/2027-01/publish"), "");

		show(employee).andExpect(jsonPath("$.entries[*].action").value(contains("MONTH_PUBLISHED")))
			.andExpect(jsonPath("$.entries[0].items[0].firstDate").value("2027-01-01"))
			.andExpect(jsonPath("$.entries[0].items[0].oldValue").value("DRAFT"))
			.andExpect(jsonPath("$.entries[0].items[0].newValue").value("PUBLISHED"));
		change(post("/api/v1/months"), "{\"month\": \"2027-02\"}");
		addHoliday("2027-06-10");
		show(employee).andExpect(jsonPath("$.entries.length()").value(1));
		show(admin).andExpect(jsonPath("$.entries[*].action")
			.value(contains("HOLIDAY_ADDED", "MONTH_CREATED", "MONTH_PUBLISHED", "HOLIDAY_ADDED")))
			// Só a criação, sem cada dia preenchido.
			.andExpect(jsonPath("$.entries[1].items.length()").value(1))
			.andExpect(jsonPath("$.entries[1].items[0].field").value("MONTH"))
			.andExpect(jsonPath("$.entries[1].items[0].oldValue").value(nullValue()))
			.andExpect(jsonPath("$.entries[1].items[0].newValue").value("DRAFT"));
	}

	@Test
	void theTeamSeesTheOnCallOnlyInPublishedDays() throws Exception {
		putOnCall(ana, bia);

		show(employee).andExpect(jsonPath("$.entries[*].action").value(contains("ON_CALL_CHANGED")))
			.andExpect(jsonPath("$.entries[0].items[*].firstDate").value(contains("2026-12-21", "2026-12-28")))
			.andExpect(jsonPath("$.entries[0].items[*].lastDate").value(contains("2026-12-27", "2026-12-31")))
			.andExpect(jsonPath("$.entries[0].items[*].oldValue").value(everyItem(nullValue())))
			.andExpect(jsonPath("$.entries[0].items[*].newValue").value(contains("Ana", "Bia")));
		show(admin).andExpect(jsonPath("$.entries[*].action").value(contains("ON_CALL_CHANGED", "ROTATION_CHANGED")))
			.andExpect(jsonPath("$.entries[1].items[0].field").value("ROTATION"))
			.andExpect(jsonPath("$.entries[1].items[0].oldValue").value(nullValue()))
			.andExpect(jsonPath("$.entries[1].items[0].newValue").value("Ana, Bia"))
			.andExpect(jsonPath("$.entries[1].items[1].firstDate").value("2027-01-01"));

		clearLog();
		putOnCall(ana, bia);
		show(admin).andExpect(jsonPath("$.entries").value(empty()));
	}

	@Test
	void whoLeavesAppearsToTheTeamWithoutTheAccount() throws Exception {
		putOnCall(ana, bia);
		jdbc.update("update assignment set status = 'VACATION' where date = '2026-12-22' and employee_id = ?",
				ana.getEmployee().getId());
		clearLog();

		change(post("/api/v1/accounts/" + ana.getId() + "/deactivate"), "");

		show(employee).andExpect(jsonPath("$.entries[*].action").value(contains("EMPLOYEE_LEFT")))
			.andExpect(jsonPath("$.entries[0].target").value(nullValue()))
			.andExpect(jsonPath("$.entries[0].items[*].field").value(contains("LEFT", "ON_CALL")))
			.andExpect(jsonPath("$.entries[0].items[0].person").value("Ana"))
			.andExpect(jsonPath("$.entries[0].items[0].firstDate").value("2026-12-18"))
			.andExpect(jsonPath("$.entries[0].items[0].lastDate").value("2026-12-31"))
			// Sai Ana e entra Bia, sem o passo intermediário em que o dia fica sem ninguém.
			.andExpect(jsonPath("$.entries[0].items[1].firstDate").value("2026-12-21"))
			.andExpect(jsonPath("$.entries[0].items[1].lastDate").value("2026-12-27"))
			.andExpect(jsonPath("$.entries[0].items[1].oldValue").value("Ana"))
			.andExpect(jsonPath("$.entries[0].items[1].newValue").value("Bia"));
		show(admin).andExpect(jsonPath("$.entries[*].action").value(contains("EMPLOYEE_LEFT", "ACCOUNT_DEACTIVATED")))
			.andExpect(jsonPath("$.entries[1].target").value("Ana"))
			.andExpect(jsonPath("$.entries[1].items[0].oldValue").value("Ana, Bia"))
			.andExpect(jsonPath("$.entries[1].items[0].newValue").value("Bia"))
			.andExpect(jsonPath("$.entries[1].items[1].firstDate").value("2027-01-01"));
		// A situação de cada dia continua guardada.
		assertThat(jdbc.queryForObject("select old_value from change_log_item where field = 'LEFT' "
				+ "and date = '2026-12-22'", String.class))
			.isEqualTo("VACATION");

		change(post("/api/v1/accounts/" + ana.getId() + "/reactivate"), "");
		show(employee).andExpect(jsonPath("$.entries[0].action").value("EMPLOYEE_JOINED"))
			.andExpect(jsonPath("$.entries[0].items[0].field").value("JOINED"))
			.andExpect(jsonPath("$.entries[0].items[0].firstDate").value("2026-12-18"));
	}

	@Test
	void onlyAdminsSeeTheAccounts() throws Exception {
		change(post("/api/v1/accounts"), """
				{"role": "ADMIN", "username": "chefe", "provisionalPassword": "segredo-provisorio"}
				""");
		change(put("/api/v1/accounts/" + ana.getId()), "{\"username\": \"ana.lima\", \"name\": \"Ana Lima\"}");
		change(put("/api/v1/accounts/" + ana.getId()), "{\"username\": \"ana.lima\", \"name\": \"Ana Lima\"}");
		change(post("/api/v1/accounts/" + ana.getId() + "/password"), "{\"provisionalPassword\": \"segredo-provisorio\"}");

		show(employee).andExpect(jsonPath("$.entries").value(empty()));
		show(admin)
			.andExpect(jsonPath("$.entries[*].action").value(contains("PASSWORD_RESET", "ACCOUNT_UPDATED", "ACCOUNT_CREATED")))
			.andExpect(jsonPath("$.entries[*].target").value(contains("Ana Lima", "Ana Lima", "chefe")))
			.andExpect(jsonPath("$.entries[0].items").value(empty()))
			.andExpect(jsonPath("$.entries[1].items.length()").value(1))
			.andExpect(jsonPath("$.entries[1].items[0].field").value("NAME"))
			.andExpect(jsonPath("$.entries[1].items[0].oldValue").value("Ana"))
			.andExpect(jsonPath("$.entries[1].items[0].newValue").value("Ana Lima"))
			.andExpect(jsonPath("$.entries[2].items[*].newValue").value(contains("chefe")))
			.andExpect(content().string(not(containsString("segredo"))));
	}

	@Test
	void whoJoinsAppearsInThePublishedMonth() throws Exception {
		change(post("/api/v1/accounts"), "{\"role\": \"EMPLOYEE\", \"username\": \"davi.luz\", \"name\": \"Davi\"}");

		show(employee).andExpect(jsonPath("$.entries[*].action").value(contains("EMPLOYEE_JOINED")))
			.andExpect(jsonPath("$.entries[0].items.length()").value(1))
			.andExpect(jsonPath("$.entries[0].items[0].person").value("Davi"))
			.andExpect(jsonPath("$.entries[0].items[0].firstDate").value("2026-12-17"))
			.andExpect(jsonPath("$.entries[0].items[0].lastDate").value("2026-12-31"));
		show(admin).andExpect(jsonPath("$.entries[1].action").value("ACCOUNT_CREATED"))
			.andExpect(jsonPath("$.entries[1].items[*].field").value(contains("USERNAME", "NAME", "JOINED")))
			.andExpect(jsonPath("$.entries[1].items[2].lastDate").value("2027-01-31"));
	}

	@Test
	void serverCommandsHaveNoAuthor() throws Exception {
		adminAccounts.create("chefe");
		adminAccounts.resetPassword("chefe");

		show(admin).andExpect(jsonPath("$.entries[*].action").value(contains("PASSWORD_RESET", "ACCOUNT_CREATED")))
			.andExpect(jsonPath("$.entries[*].author").value(everyItem(nullValue())))
			.andExpect(jsonPath("$.authors").value(empty()));
		show(employee).andExpect(jsonPath("$.entries").value(empty()));
	}

	@Test
	void filtersByAuthorWithoutListingWhoOnlyMadeHiddenChanges() throws Exception {
		createAdmin("chefe");
		addHoliday("2026-12-22");
		Cookie first = admin;
		admin = sessionOf("chefe");
		addHoliday("2027-01-20");

		show(first).andExpect(jsonPath("$.authors[*].name").value(contains("admin", "chefe")));
		show(employee).andExpect(jsonPath("$.authors[*].name").value(contains("admin")));
		show(first, "account=" + adminAccount.getId()).andExpect(jsonPath("$.entries.length()").value(1))
			.andExpect(jsonPath("$.entries[0].author.name").value("admin"))
			.andExpect(jsonPath("$.authors.length()").value(2));
		long other = accounts.findByUsername("chefe").orElseThrow().getId();
		show(employee, "account=" + other).andExpect(jsonPath("$.entries").value(empty()));
		show(first, "account=999").andExpect(jsonPath("$.entries").value(empty()));
	}

	@Test
	void comesInPagesFromTheMostRecent() throws Exception {
		for (int index = 0; index < 11; index++) {
			addHoliday("2026-12-22");
			change(delete("/api/v1/holidays/2026-12-22"), "");
		}
		String first = show(employee).andExpect(jsonPath("$.entries.length()").value(20))
			.andExpect(jsonPath("$.hasMore").value(true))
			.andExpect(jsonPath("$.entries[0].action").value("HOLIDAY_REMOVED"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		String second = show(employee, "page=2").andExpect(jsonPath("$.entries.length()").value(2))
			.andExpect(jsonPath("$.hasMore").value(false))
			.andExpect(jsonPath("$.entries[1].action").value("HOLIDAY_ADDED"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat((Integer) JsonPath.read(first, "$.entries[19].id"))
			.isGreaterThan((Integer) JsonPath.read(second, "$.entries[0].id"));

		show(employee, "page=" + Integer.MAX_VALUE).andExpect(jsonPath("$.entries").value(empty()));
		for (String invalid : List.of("page=0", "page=-1", "page=abc", "account=abc")) {
			mockMvc.perform(get(CHANGE_LOG + "?" + invalid).cookie(employee)).andExpect(status().isBadRequest());
		}
	}

	private ResultActions show(Cookie session) throws Exception {
		return show(session, "");
	}

	private ResultActions show(Cookie session, String query) throws Exception {
		return mockMvc.perform(get(CHANGE_LOG + "?" + query).cookie(session)).andExpect(status().isOk());
	}

	private void change(MockHttpServletRequestBuilder request, String body) throws Exception {
		mockMvc.perform(write(request, body).cookie(admin)).andExpect(status().is2xxSuccessful());
	}

	private void addHoliday(String date) throws Exception {
		change(post("/api/v1/holidays"), "{\"date\": \"" + date + "\", \"name\": \"Recesso\"}");
	}

	private void putOnCall(Account... order) throws Exception {
		String rotation = mockMvc.perform(get("/api/v1/on-call/rotation").cookie(admin))
			.andReturn()
			.getResponse()
			.getContentAsString();
		change(put("/api/v1/on-call/rotation"), """
				{"seenEmployeeIds": %s, "employeeIds": %s}
				""".formatted(JsonPath.read(rotation, "$.turns[*].employeeId").toString(),
				Arrays.stream(order).map(account -> account.getEmployee().getId()).toList()));
	}

	private void clearLog() {
		jdbc.execute("truncate change_log, change_log_item");
	}

}
