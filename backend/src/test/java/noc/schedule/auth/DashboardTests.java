package noc.schedule.auth;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

class DashboardTests extends AuthTestSupport {

	private Cookie admin;

	private Cookie employee;

	private Account ana;

	private Account bia;

	/** Dezembro publicado e janeiro em rascunho. Bia está no plantão desta semana, e Ana na próxima. */
	@BeforeEach
	void prepare() throws Exception {
		createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		jdbc.update("update employee set start_date = '2026-01-01'");
		// Quarta-feira.
		clock.set(Instant.parse("2026-12-23T15:00:00Z"));
		admin = sessionOf("admin");
		employee = sessionOf("ana.lima");
		change(put("/api/v1/on-call/rotation"), """
				{"seenEmployeeIds": [], "employeeIds": [%d, %d]}""".formatted(id(ana), id(bia)));
		change(post("/api/v1/months"), "{\"month\": \"2026-12\"}");
		change(post("/api/v1/months"), "{\"month\": \"2027-01\"}");
		change(post("/api/v1/months/2026-12/publish"), "");
	}

	@Test
	void showsTheNextDaysOnlyFromPublishedMonthsToEmployees() throws Exception {
		show(employee).andExpect(jsonPath("$.today").value("2026-12-23"))
			.andExpect(jsonPath("$.days[*].date")
				.value(contains("2026-12-23", "2026-12-24", "2026-12-25", "2026-12-26", "2026-12-27", "2026-12-28",
						"2026-12-29")))
			.andExpect(jsonPath("$.days[2].holiday").value("Natal"))
			.andExpect(jsonPath("$.people[*].name").value(contains("Ana", "Bia")))
			.andExpect(jsonPath("$.holidays[*].date").value(contains("2026-12-25", "2027-01-01", "2027-03-26")))
			// Janeiro ainda é rascunho: a equipe não vê o dia do Ano Novo.
			.andExpect(jsonPath("$.holidays[1].day").value(nullValue()))
			.andExpect(jsonPath("$.holidays[0].day.date").value("2026-12-25"))
			.andExpect(jsonPath("$.warnings").value(empty()));
		show(admin).andExpect(jsonPath("$.holidays[1].day.date").value("2027-01-01"));

		clock.set(Instant.parse("2026-12-29T15:00:00Z"));
		show(sessionOf("ana.lima")).andExpect(jsonPath("$.days[*].date")
			.value(contains("2026-12-29", "2026-12-30", "2026-12-31")));
	}

	@Test
	void findsTheNextWorkOnASpecialDayAndTheNextDayOff() throws Exception {
		show(employee).andExpect(jsonPath("$.nextSpecialDays").value(empty()))
			.andExpect(jsonPath("$.nextOff.date").value("2026-12-25"))
			.andExpect(jsonPath("$.nextOff.status").value("OFF"))
			.andExpect(jsonPath("$.onCall.employeeId").value(id(bia)))
			.andExpect(jsonPath("$.onCall.until").value("2026-12-27"))
			.andExpect(jsonPath("$.ownOnCallFrom").value("2026-12-28"));

		String version = jdbc.queryForObject("select version from schedule_day where date = '2026-12-27'",
				String.class);
		change(patch("/api/v1/assignments"), """
				{"days": [{"date": "2026-12-27", "version": %s, "assignments": [{"employeeId": %d, "status": "WORK"}]}]}
				""".formatted(version, id(ana)));
		change(post("/api/v1/assignments/period"), """
				{"employeeId": %d, "status": "VACATION", "firstDate": "2026-12-24", "lastDate": "2026-12-24"}
				""".formatted(id(ana)));
		show(employee).andExpect(jsonPath("$.nextSpecialDays[*].date").value(contains("2026-12-27")))
			.andExpect(jsonPath("$.nextOff.date").value("2026-12-24"))
			.andExpect(jsonPath("$.nextOff.status").value("VACATION"))
			.andExpect(jsonPath("$.ownOnCallFrom").value("2026-12-28"));
	}

	@Test
	void showsTheWholeNextWeekendAndTheWarningsToAdmins() throws Exception {
		show(admin).andExpect(jsonPath("$.nextSpecialDays[*].date").value(contains("2026-12-25")))
			.andExpect(jsonPath("$.nextOff").value(nullValue()))
			.andExpect(jsonPath("$.ownOnCallFrom").value(nullValue()))
			.andExpect(jsonPath("$.warnings[*].firstDate").value(contains("2026-12-25")))
			.andExpect(jsonPath("$.warnings[*].lastDate").value(contains("2026-12-27")))
			.andExpect(jsonPath("$.warnings[0].kind").value("NOBODY_WORKING"));

		change(post("/api/v1/assignments/period"), """
				{"employeeId": %d, "status": "ABSENCE", "firstDate": "2026-12-30", "lastDate": "2027-01-05"}
				""".formatted(id(ana)));
		clock.set(Instant.parse("2026-12-26T15:00:00Z"));
		show(sessionOf("admin")).andExpect(jsonPath("$.nextSpecialDays[*].date").value(contains("2026-12-26",
				"2026-12-27")))
			// Só até o fim de dezembro: janeiro ainda é rascunho.
			.andExpect(jsonPath("$.warnings[*].kind").value(contains("NOBODY_WORKING", "ON_CALL_AWAY")))
			.andExpect(jsonPath("$.warnings[1].firstDate").value("2026-12-30"))
			.andExpect(jsonPath("$.warnings[1].lastDate").value("2026-12-31"))
			.andExpect(jsonPath("$.warnings[1].employeeId").value(id(ana)))
			.andExpect(jsonPath("$.warnings[1].status").value("ABSENCE"));
	}

	@Test
	void nothingFromADraftReachesEmployees() throws Exception {
		jdbc.execute("truncate schedule_month, schedule_day, assignment cascade");
		change(post("/api/v1/months"), "{\"month\": \"2026-12\"}");
		show(employee).andExpect(jsonPath("$.days").value(empty()))
			.andExpect(jsonPath("$.people").value(empty()))
			.andExpect(jsonPath("$.onCall").value(nullValue()))
			.andExpect(jsonPath("$.nextSpecialDays").value(empty()))
			.andExpect(jsonPath("$.nextOff").value(nullValue()))
			.andExpect(jsonPath("$.ownOnCallFrom").value(nullValue()))
			.andExpect(jsonPath("$.holidays[0].date").value("2026-12-25"))
			.andExpect(jsonPath("$.holidays[*].day").value(contains(nullValue(), nullValue(), nullValue())));
		show(admin).andExpect(jsonPath("$.days.length()").value(7)).andExpect(jsonPath("$.warnings").value(empty()));
	}

	@Test
	void worksWithoutAnyMonth() throws Exception {
		jdbc.execute("truncate schedule_month, schedule_day, assignment cascade");
		show(employee).andExpect(jsonPath("$.days").value(empty()))
			.andExpect(jsonPath("$.onCall").value(nullValue()))
			.andExpect(jsonPath("$.nextSpecialDays").value(empty()))
			.andExpect(jsonPath("$.holidays.length()").value(3));
		show(admin).andExpect(jsonPath("$.warnings").value(empty()));
		mockMvc.perform(get("/api/v1/dashboard")).andExpect(status().isUnauthorized());
	}

	private ResultActions show(Cookie session) throws Exception {
		return mockMvc.perform(get("/api/v1/dashboard").cookie(session)).andExpect(status().isOk());
	}

	private void change(MockHttpServletRequestBuilder request, String body) throws Exception {
		mockMvc.perform(write(request, body).cookie(admin)).andExpect(status().is2xxSuccessful());
	}

	private static Long id(Account account) {
		return account.getEmployee().getId();
	}

}
