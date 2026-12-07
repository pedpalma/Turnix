package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class CalendarTests extends AuthTestSupport {

	private static final String LINK = "/api/v1/calendar/link";

	private Cookie admin;

	private Account ana;

	private Account bia;

	/**
	 * Dezembro publicado e janeiro em rascunho, numa quinta-feira, 17. Ana trabalha no sábado, 19, e no Natal, fica
	 * no plantão da semana de 21 e tira férias de 28 de dezembro a 8 de janeiro. Bia trabalha no domingo, 20, e fica
	 * no plantão da semana de 28.
	 */
	@BeforeEach
	void prepareSchedule() throws Exception {
		createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		jdbc.update("update employee set start_date = '2026-01-01'");
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		admin = sessionOf("admin");
		asAdmin(post("/api/v1/months"), "{\"month\": \"2026-12\"}");
		asAdmin(post("/api/v1/months"), "{\"month\": \"2027-01\"}");
		asAdmin(post("/api/v1/months/2026-12/publish"), "");
		setStatus("2026-12-19", ana, "WORK");
		setStatus("2026-12-20", bia, "WORK");
		setStatus("2026-12-25", ana, "WORK");
		asAdmin(post("/api/v1/assignments/period"), """
				{"employeeId": %d, "status": "VACATION", "firstDate": "2026-12-28", "lastDate": "2027-01-08"}
				""".formatted(id(ana)));
		asAdmin(put("/api/v1/on-call/rotation"),
				"{\"seenEmployeeIds\": [], \"employeeIds\": [%d, %d]}".formatted(id(ana), id(bia)));
	}

	@Test
	void countsTheMonthForEveryoneWhoSeesIt() throws Exception {
		for (Cookie session : List.of(admin, sessionOf("bia.reis"))) {
			mockMvc.perform(get("/api/v1/months/2026-12/count").cookie(session))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.month").value("2026-12"))
				.andExpect(jsonPath("$.people[*].name").value(contains("Ana", "Bia")))
				.andExpect(jsonPath("$.people[*].weekends").value(contains(1, 1)))
				.andExpect(jsonPath("$.people[*].holidays").value(contains(1, 0)))
				.andExpect(jsonPath("$.people[*].doubleOffs").value(contains(3, 3)));
		}
		mockMvc.perform(get("/api/v1/months/2027-01/count").cookie(admin)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/months/2027-01/count").cookie(sessionOf("bia.reis")))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/v1/months/2026-12/count")).andExpect(status().isUnauthorized());
	}

	@Test
	void onlyTheEmployeeManagesTheirLink() throws Exception {
		mockMvc.perform(get(LINK)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(LINK).cookie(admin)).andExpect(status().isForbidden());
		mockMvc.perform(write(post(LINK), "").cookie(admin)).andExpect(status().isForbidden());
		createFirstAccessEmployee("davi.melo", "Davi");
		mockMvc.perform(get(LINK).cookie(sessionOf("davi.melo"))).andExpect(status().isForbidden());

		Cookie session = sessionOf("ana.lima");
		mockMvc.perform(get(LINK).cookie(session)).andExpect(status().isOk()).andExpect(jsonPath("$.path").isEmpty());
		mockMvc.perform(post(LINK).cookie(session)).andExpect(status().isForbidden());
		String first = renew(session);
		assertThat(first).matches("/api/v1/calendar/[A-Za-z0-9_-]{43}\\.ics");
		mockMvc.perform(get(LINK).cookie(session)).andExpect(jsonPath("$.path").value(first));
		mockMvc.perform(get(first)).andExpect(status().isOk());

		String second = renew(session);
		assertThat(second).isNotEqualTo(first);
		mockMvc.perform(get(first)).andExpect(status().isNotFound());
		mockMvc.perform(get(second)).andExpect(status().isOk());
		mockMvc.perform(get(LINK).cookie(sessionOf("bia.reis"))).andExpect(jsonPath("$.path").isEmpty());
	}

	@Test
	void theCalendarShowsOnlyWhatIsUnusualForThePerson() throws Exception {
		String path = renew(sessionOf("ana.lima"));
		String calendar = mockMvc.perform(get(path))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Type", "text/calendar;charset=UTF-8"))
			.andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(content().string(matchesPattern("(?s)BEGIN:VCALENDAR\r\n.*END:VCALENDAR\r\n")))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(calendar).contains("X-WR-CALNAME:Escala de Ana\r\n").doesNotContain("Bia");
		// As férias só até o fim de dezembro: janeiro está em rascunho.
		assertThat(events(calendar)).containsExactly("20261219 20261220 Trabalho", "20261225 20261226 Trabalho",
				"20261228 20270101 Férias", "20261221 20261228 Plantão");
		assertThat(calendar).doesNotContain("Folga");
	}

	@Test
	void aWeekdayOffAppearsAndAColleagueLeavingChangesNothing() throws Exception {
		jdbc.update("update assignment set status = 'OFF' where employee_id = ? and date = '2026-12-18'", id(ana));
		String path = renew(sessionOf("ana.lima"));
		assertThat(events(mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString()))
			.contains("20261218 20261219 Folga");

		mockMvc.perform(get("/api/v1/calendar/unknown.ics")).andExpect(status().isNotFound());
		asAdmin(post("/api/v1/accounts/" + bia.getId() + "/deactivate"), "");
		mockMvc.perform(get(path)).andExpect(status().isOk());
	}

	@Test
	void longNamesAreFoldedAndEscaped() throws Exception {
		String name = "Ana Conceição, Gonçalves; Araújo Maranhão Fontes de Sá";
		jdbc.update("update employee set name = ? where id = ?", name, id(ana));
		String calendar = mockMvc.perform(get(renew(sessionOf("ana.lima")))).andReturn().getResponse()
			.getContentAsString();

		for (String line : calendar.split("\r\n")) {
			assertThat(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
		}
		assertThat(calendar.replace("\r\n ", "")).contains("X-WR-CALNAME:Escala de "
				+ name.replace(",", "\\,").replace(";", "\\;") + "\r\n");
	}

	@Test
	void anEventGoesOnWhenTheNextMonthIsPublished() throws Exception {
		String path = renew(sessionOf("ana.lima"));
		asAdmin(post("/api/v1/months/2027-01/publish"), "");
		assertThat(events(mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString()))
			.contains("20261228 20270109 Férias");
		mockMvc.perform(head(path)).andExpect(status().isOk());
	}

	@Test
	void leavingTheTeamDropsTheLink() throws Exception {
		String path = renew(sessionOf("ana.lima"));
		asAdmin(post("/api/v1/accounts/" + ana.getId() + "/deactivate"), "");
		mockMvc.perform(get(path)).andExpect(status().isNotFound());
		asAdmin(post("/api/v1/accounts/" + ana.getId() + "/reactivate"), "");
		mockMvc.perform(get(path)).andExpect(status().isNotFound());
		mockMvc.perform(get(LINK).cookie(sessionOf("ana.lima"))).andExpect(jsonPath("$.path").isEmpty());
	}

	@Test
	void backupsLeaveTheLinkOut() throws Exception {
		String path = renew(sessionOf("ana.lima"));
		String token = path.substring(path.lastIndexOf('/') + 1, path.length() - ".ics".length());
		String backup = mockMvc.perform(write(post("/api/v1/backups"), "").cookie(admin))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(backup).contains("COPY employee (").doesNotContain("calendar_token").doesNotContain(token);
	}

	private String renew(Cookie session) throws Exception {
		String json = mockMvc.perform(write(post(LINK), "").cookie(session))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(json, "$.path");
	}

	/** Cada evento como "início fim título". */
	private static List<String> events(String calendar) {
		Matcher matcher = Pattern
			.compile("DTSTART;VALUE=DATE:(\\d{8})\r\nDTEND;VALUE=DATE:(\\d{8})\r\nSUMMARY:([^\r]+)\r\n")
			.matcher(calendar);
		return matcher.results().map(result -> result.group(1) + " " + result.group(2) + " " + result.group(3))
			.toList();
	}

	private void setStatus(String date, Account person, String status) throws Exception {
		int version = jdbc.queryForObject("select version from schedule_day where date = ?::date", Integer.class,
				date);
		asAdmin(patch("/api/v1/assignments"), """
				{"days": [{"date": "%s", "version": %d, "assignments": [{"employeeId": %d, "status": "%s"}]}]}
				""".formatted(date, version, id(person), status));
	}

	private void asAdmin(MockHttpServletRequestBuilder request, String body) throws Exception {
		mockMvc.perform(write(request, body).cookie(admin)).andExpect(status().is2xxSuccessful());
	}

	private static Long id(Account account) {
		return account.getEmployee().getId();
	}

}
