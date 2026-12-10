package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class HrAccessTests extends AuthTestSupport {

	private Cookie admin;

	private Cookie hr;

	private Account ana;

	private Account bia;

	/** Dezembro publicado e janeiro em rascunho. Ana trabalha no sábado, 19, e Bia folga nele. */
	@BeforeEach
	void prepareSchedule() throws Exception {
		createAdmin("admin");
		createHr("rh.silva");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		jdbc.update("update employee set start_date = '2026-01-01'");
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		admin = sessionOf("admin");
		hr = sessionOf("rh.silva");
		asAdmin(post("/api/v1/months"), "{\"month\": \"2026-12\"}");
		asAdmin(post("/api/v1/months"), "{\"month\": \"2027-01\"}");
		asAdmin(post("/api/v1/months/2026-12/publish"), "");
		jdbc.update("update assignment set status = 'WORK' where employee_id = ? and date = '2026-12-19'",
				ana.getEmployee().getId());
	}

	@Test
	void theAdminCreatesAnHrAccountWithoutAPlaceInTheSchedule() throws Exception {
		mockMvc.perform(write(post("/api/v1/accounts"), """
				{"role": "HR", "username": "rh.costa", "name": "Rita", "fixedDayOff": "MONDAY"}
				""").cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").value("Esta conta não aparece na escala e não tem nome."))
			.andExpect(jsonPath("$.errors.fixedDayOff").exists());
		mockMvc.perform(write(post("/api/v1/accounts"), """
				{"role": "HR", "username": "rh.costa"}
				""").cookie(admin))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.account.role").value("HR"))
			.andExpect(jsonPath("$.account.name").doesNotExist());
		show(admin, "/api/v1/months/2027-01").andExpect(jsonPath("$.people[*].name").value(contains("Ana", "Bia")));
		me(hr).andExpect(jsonPath("$.role").value("HR")).andExpect(jsonPath("$.employeeId").doesNotExist());
	}

	@Test
	void hrSeesWhatTheAdminSees() throws Exception {
		show(hr, "/api/v1/months").andExpect(jsonPath("$.months[*].status").value(contains("PUBLISHED", "DRAFT")))
			.andExpect(jsonPath("$.creatable").value(empty()));
		show(hr, "/api/v1/months/2027-01").andExpect(jsonPath("$.status").value("DRAFT"));
		show(hr, "/api/v1/months/2027-01/count");
		show(hr, "/api/v1/months/2027-01/spreadsheet");
		show(hr, "/api/v1/accounts").andExpect(jsonPath("$[*].username", hasItem("rh.silva")));
		show(hr, "/api/v1/holidays");
		show(hr, "/api/v1/on-call/rotation");
		show(hr, "/api/v1/schedule-rules");
		show(hr, "/api/v1/dashboard").andExpect(jsonPath("$.warnings").isArray());
		// O histórico completo, com as mudanças do rascunho.
		show(hr, "/api/v1/change-log").andExpect(jsonPath("$.entries[*].action", hasItem("MONTH_CREATED")));
		show(sessionOf("ana.lima"), "/api/v1/change-log")
			.andExpect(jsonPath("$.entries[*].action", not(hasItem("MONTH_CREATED"))));
	}

	@Test
	void hrChangesNothing() throws Exception {
		String rotation = "{\"seenEmployeeIds\": [], \"employeeIds\": []}";
		for (MockHttpServletRequestBuilder request : List.of(write(post("/api/v1/months"), "{\"month\": \"2027-02\"}"),
				write(post("/api/v1/months/2027-01/publish"), ""), write(put("/api/v1/days/2026-12-22"), "{}"),
				write(patch("/api/v1/assignments"), "{\"days\": []}"), write(post("/api/v1/assignments/period"), "{}"),
				write(post("/api/v1/accounts"), "{\"role\": \"EMPLOYEE\"}"),
				write(put("/api/v1/accounts/" + ana.getId()), "{}"),
				write(post("/api/v1/accounts/" + ana.getId() + "/deactivate"), ""),
				write(post("/api/v1/accounts/" + ana.getId() + "/reactivate"), ""),
				write(post("/api/v1/accounts/" + ana.getId() + "/password"), "{}"),
				write(post("/api/v1/holidays"), "{}"),
				delete("/api/v1/holidays/2026-12-30").header("Origin", ORIGIN),
				write(put("/api/v1/on-call/rotation"), rotation),
				write(put("/api/v1/schedule-rules"), "{\"fixedDaysOff\": true}"), write(post("/api/v1/backups"), ""),
				write(post("/api/v1/backups/verify"), ""), write(post("/api/v1/backups/restore"), ""),
				get("/api/v1/calendar/link"), get("/api/v1/swaps/options"), write(post("/api/v1/swaps"), "{}"))) {
			mockMvc.perform(request.cookie(hr)).andExpect(status().isForbidden());
		}
		assertThat(jdbc.queryForObject("select count(*) from schedule_month", Integer.class)).isEqualTo(2);
	}

	@Test
	void theAdminEditsDeactivatesAndReactivatesAnHrAccount() throws Exception {
		Long id = accounts.findByUsername("rh.silva").orElseThrow().getId();
		mockMvc.perform(write(put("/api/v1/accounts/" + id), "{\"username\": \"rh.souza\"}").cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.username").value("rh.souza"))
			.andExpect(jsonPath("$.role").value("HR"));
		mockMvc.perform(write(post("/api/v1/accounts/" + id + "/deactivate"), "").cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.active").value(false));
		me(hr).andExpect(status().isUnauthorized());
		mockMvc.perform(write(post("/api/v1/accounts/" + id + "/reactivate"), "").cookie(admin))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.active").value(true));
		show(sessionOf("rh.souza"), "/api/v1/months");
	}

	@Test
	void anHrAccountWithAProvisionalPasswordOnlyCreatesItsPassword() throws Exception {
		jdbc.update("update account set must_change_password = true where username = 'rh.silva'");
		mockMvc.perform(get("/api/v1/months").cookie(hr))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
		mockMvc.perform(write(post("/api/v1/notifications/read"), "{\"upTo\": 1}").cookie(hr))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
	}

	@Test
	void hrFollowsSwapsWithoutDeciding() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		mockMvc.perform(write(post("/api/v1/swaps"), """
				{"colleagueId": %d, "requesterDate": "2026-12-19", "colleagueDate": "2026-12-20"}
				""".formatted(bia.getEmployee().getId())).cookie(requester)).andExpect(status().isBadRequest());
		jdbc.update("update assignment set status = 'WORK' where employee_id = ? and date = '2026-12-20'",
				bia.getEmployee().getId());
		mockMvc.perform(write(post("/api/v1/swaps"), """
				{"colleagueId": %d, "requesterDate": "2026-12-19", "colleagueDate": "2026-12-20"}
				""".formatted(bia.getEmployee().getId())).cookie(requester)).andExpect(status().isCreated());
		Long id = jdbc.queryForObject("select id from swap_request", Long.class);
		mockMvc.perform(write(post("/api/v1/swaps/" + id + "/accept"), "").cookie(sessionOf("bia.reis")))
			.andExpect(status().isOk());

		show(hr, "/api/v1/swaps").andExpect(jsonPath("$.swaps[*].status").value(contains("PENDING_ADMIN")))
			.andExpect(jsonPath("$.swaps[0].actions").value(empty()));
		for (String action : List.of("approve", "reject", "cancel", "accept")) {
			mockMvc.perform(write(post("/api/v1/swaps/" + id + "/" + action), "").cookie(hr))
				.andExpect(status().isForbidden());
		}
		// O aviso da troca aceita vai só para os admins; o RH só tem o de dezembro publicado.
		show(hr, "/api/v1/notifications")
			.andExpect(jsonPath("$.notifications[*].type").value(contains("MONTH_PUBLISHED")));
	}

	@Test
	void hrIsToldWhenAMonthIsPublished() throws Exception {
		asAdmin(post("/api/v1/months/2027-01/publish"), "");
		show(hr, "/api/v1/notifications")
			.andExpect(jsonPath("$.notifications[*].text").value(contains("A escala de janeiro de 2027 foi publicada.",
					"A escala de dezembro de 2026 foi publicada.")));
		mockMvc.perform(write(post("/api/v1/notifications/read"), "{\"upTo\": 999999}").cookie(hr))
			.andExpect(status().isNoContent());
		show(hr, "/api/v1/notifications").andExpect(jsonPath("$.unread").value(0));
	}

	private ResultActions show(Cookie session, String path) throws Exception {
		return mockMvc.perform(get(path).cookie(session)).andExpect(status().isOk());
	}

	private void asAdmin(MockHttpServletRequestBuilder request, String body) throws Exception {
		mockMvc.perform(write(request, body).cookie(admin)).andExpect(status().is2xxSuccessful());
	}

}
