package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasKey;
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
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class SwapTests extends AuthTestSupport {

	private static final String SWAPS = "/api/v1/swaps";

	private Cookie admin;

	private Account ana;

	private Account bia;

	private Account caio;

	/**
	 * Dezembro publicado e janeiro em rascunho, numa quinta-feira, 17. Ana trabalha no sábado, 19; Bia, no domingo,
	 * 20; Caio, no sábado, 26. Nos outros fins de semana e feriados, todos folgam.
	 */
	@BeforeEach
	void prepareSchedule() throws Exception {
		createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		caio = createEmployee("caio.luz", "Caio");
		jdbc.update("update employee set start_date = '2026-01-01'");
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		admin = sessionOf("admin");
		asAdmin(post("/api/v1/months"), "{\"month\": \"2026-12\"}");
		asAdmin(post("/api/v1/months"), "{\"month\": \"2027-01\"}");
		asAdmin(post("/api/v1/months/2026-12/publish"), "");
		setWork("2026-12-19", ana);
		setWork("2026-12-20", bia);
		setWork("2026-12-26", caio);
		jdbc.execute("truncate change_log, change_log_item");
	}

	@Test
	void aSwapLeavingTheListBetweenPagesDoesNotHideAnother() throws Exception {
		// 25 abertas, uma por dia a partir de 20/12, e 25 concluídas, uma por hora.
		jdbc.update("insert into swap_request (requester_id, colleague_id, requester_date, colleague_date, status, "
				+ "created_at) select ?, ?, date '2026-12-20' + n, date '2026-12-21' + n, 'PENDING_COLLEAGUE', now() "
				+ "from generate_series(0, 24) n", ana.getEmployee().getId(), bia.getEmployee().getId());
		jdbc.update("insert into swap_request (requester_id, colleague_id, requester_date, colleague_date, status, "
				+ "created_at, decided_at) select ?, ?, date '2027-03-01' + n, date '2027-03-02' + n, 'CANCELLED', "
				+ "timestamptz '2026-12-01 10:00:00.123456Z', timestamptz '2026-12-01 10:00:00.123456Z' + n * "
				+ "interval '1 hour' from generate_series(0, 24) n", ana.getEmployee().getId(), bia.getEmployee().getId());

		String next = list("?state=open").andExpect(jsonPath("$.swaps.length()").value(20))
			.andExpect(jsonPath("$.swaps[0].requesterDate").value("2026-12-20"))
			.andExpect(jsonPath("$.hasMore").value(true))
			.andReturn()
			.getResponse()
			.getContentAsString()
			.replaceAll(".*\"next\":\"([^\"]+)\".*", "$1");
		// Uma troca da primeira página sai da lista antes da segunda.
		jdbc.update("update swap_request set status = 'CANCELLED', decided_at = now() "
				+ "where requester_date = '2026-12-20'");
		list("?state=open&after=" + next).andExpect(jsonPath("$.swaps.length()").value(5))
			.andExpect(jsonPath("$.swaps[0].requesterDate").value("2027-01-09"))
			.andExpect(jsonPath("$.hasMore").value(false))
			.andExpect(jsonPath("$.next").doesNotExist());

		String closed = list("?state=closed").andExpect(jsonPath("$.swaps.length()").value(20))
			.andReturn()
			.getResponse()
			.getContentAsString()
			.replaceAll(".*\"next\":\"([^\"]+)\".*", "$1");
		// A troca cancelada há pouco é a mais recente e ficou na primeira página; a segunda segue de onde parou.
		list("?state=closed&after=" + closed).andExpect(jsonPath("$.swaps.length()").value(6))
			.andExpect(jsonPath("$.swaps[5].requesterDate").value("2027-03-01"));
		for (String invalid : List.of("?state=open&after=invented", "?state=open&after=+999999999-12-30_1",
				"?state=closed&after=+300000-01-01T00:00:00Z_1", "?state=closed&after=2027-01-01_1")) {
			list(invalid).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.after").exists());
		}
	}

	@Test
	void eachStepBelongsToItsRole() throws Exception {
		Cookie employee = sessionOf("ana.lima");
		Long id = request(employee, bia, "2026-12-19", "2026-12-20");

		mockMvc.perform(get(SWAPS)).andExpect(status().isUnauthorized());
		for (MockHttpServletRequestBuilder request : List.of(get(SWAPS + "/options"),
				write(post(SWAPS), body(bia, "2026-12-19", "2026-12-20")), write(post(path(id, "accept")), ""),
				write(post(path(id, "cancel")), ""))) {
			mockMvc.perform(request.cookie(admin)).andExpect(status().isForbidden());
		}
		mockMvc.perform(write(post(path(id, "approve")), "").cookie(employee)).andExpect(status().isForbidden());
		mockMvc.perform(write(post(path(id, "accept")), "").cookie(sessionOf("caio.luz")))
			.andExpect(status().isNotFound());
		mockMvc.perform(write(post(path(id, "accept")), "").cookie(employee))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SWAP_CHANGED"));

		createFirstAccessEmployee("davi.melo", "Davi");
		mockMvc.perform(get(SWAPS).cookie(sessionOf("davi.melo"))).andExpect(status().isForbidden());
	}

	@Test
	void aSwapGoesThroughTheColleagueAndTheAdmin() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		Cookie colleague = sessionOf("bia.reis");
		mockMvc.perform(get(SWAPS + "/options").cookie(requester))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.dates").value(contains("2026-12-19")))
			.andExpect(jsonPath("$.colleagues").value(empty()));
		mockMvc.perform(get(SWAPS + "/options?date=2026-12-19").cookie(requester))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.colleagues[*].name").value(contains("Bia", "Caio")))
			.andExpect(jsonPath("$.colleagues[0].dates").value(contains("2026-12-20")))
			.andExpect(jsonPath("$.colleagues[1].dates").value(contains("2026-12-26")));

		mockMvc.perform(write(post(SWAPS), body(bia, "2026-12-19", "2026-12-20")).cookie(requester))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("PENDING_COLLEAGUE"))
			.andExpect(jsonPath("$.requester.name").value("Ana"))
			.andExpect(jsonPath("$.colleague.name").value("Bia"))
			.andExpect(jsonPath("$.actions").value(contains("CANCEL")));
		Long id = onlyOpenSwap(colleague).andExpect(jsonPath("$.swaps[0].actions").value(contains("ACCEPT", "REJECT")))
			.andReturn()
			.getResponse()
			.getContentAsString()
			.transform(json -> ((Number) JsonPath.read(json, "$.swaps[0].id")).longValue());
		mockMvc.perform(get(SWAPS).cookie(sessionOf("caio.luz"))).andExpect(jsonPath("$.swaps").value(empty()));

		perform(colleague, id, "accept").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PENDING_ADMIN"))
			.andExpect(jsonPath("$.actions").value(empty()));
		onlyOpenSwap(admin).andExpect(jsonPath("$.swaps[0].actions").value(contains("APPROVE", "REJECT")));
		perform(admin, id, "approve").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));

		assertThat(statuses("2026-12-19")).containsExactly("OFF", "WORK", "OFF");
		assertThat(statuses("2026-12-20")).containsExactly("WORK", "OFF", "OFF");
		mockMvc.perform(get(SWAPS).cookie(requester)).andExpect(jsonPath("$.swaps").value(empty()));
		mockMvc.perform(get(SWAPS + "?state=closed").cookie(requester))
			.andExpect(jsonPath("$.swaps[*].status").value(contains("APPROVED")))
			.andExpect(jsonPath("$.hasMore").value(false));
		mockMvc.perform(get("/api/v1/change-log").cookie(sessionOf("caio.luz")))
			.andExpect(jsonPath("$.entries[*].action").value(contains("SWAP_APPROVED")))
			.andExpect(jsonPath("$.entries[0].items[*].person").value(contains("Ana", "Ana", "Bia", "Bia")))
			.andExpect(jsonPath("$.entries[0].items[*].firstDate")
				.value(contains("2026-12-19", "2026-12-20", "2026-12-19", "2026-12-20")))
			.andExpect(jsonPath("$.entries[0].items[*].newValue").value(contains("OFF", "WORK", "WORK", "OFF")));
	}

	@Test
	void onlyOffersDaysThatCanStillBeSwapped() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		// Já passou, e janeiro está em rascunho.
		setWork("2026-12-13", ana);
		jdbc.update("update assignment set status = 'WORK' where employee_id = ? and date = '2027-01-02'", id(ana));

		// A terça, 22, é dia útil, e ninguém folga naquela semana: não há com quem trocá-la.
		for (String[] wrong : new String[][] { { "requesterDate", "2026-12-20", "2026-12-26" },
				{ "requesterDate", "2026-12-13", "2026-12-20" }, { "requesterDate", "2027-01-02", "2026-12-20" },
				{ "requesterDate", "2026-12-22", "2026-12-20" }, { "colleagueDate", "2026-12-19", "2026-12-26" },
				{ "colleagueDate", "2026-12-19", "2026-12-19" } }) {
			mockMvc.perform(write(post(SWAPS), body(bia, wrong[1], wrong[2])).cookie(requester))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors", hasKey(wrong[0])));
		}
		mockMvc.perform(write(post(SWAPS), body(ana, "2026-12-19", "2026-12-26")).cookie(requester))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors", hasKey("colleagueId")));
		mockMvc.perform(get(SWAPS + "/options?date=2026-12-20").cookie(requester))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors", hasKey("date")));
		assertThat(jdbc.queryForObject("select count(*) from swap_request", Integer.class)).isZero();
	}

	@Test
	void twoPeopleSwapTheirWeekdaysOffInTheSameWeek() throws Exception {
		// Ana folga na terça, 22, e Bia na quarta, 23. Na semana seguinte, Ana folga na terça, 29.
		setOff(ana, "2026-12-22", "2026-12-29");
		setOff(bia, "2026-12-23");
		Cookie requester = sessionOf("ana.lima");
		mockMvc.perform(get(SWAPS + "/options").cookie(requester))
			.andExpect(jsonPath("$.dates").value(contains("2026-12-19", "2026-12-23")));
		mockMvc.perform(get(SWAPS + "/options?date=2026-12-23").cookie(requester))
			.andExpect(jsonPath("$.colleagues[*].name").value(contains("Bia")))
			.andExpect(jsonPath("$.colleagues[0].dates").value(contains("2026-12-22")));
		// Quem não tem com quem trocar no dia útil não o vê entre os seus.
		mockMvc.perform(get(SWAPS + "/options").cookie(sessionOf("caio.luz")))
			.andExpect(jsonPath("$.dates").value(contains("2026-12-26")));

		Long id = request(requester, bia, "2026-12-23", "2026-12-22");
		perform(sessionOf("bia.reis"), id, "accept").andExpect(status().isOk());
		perform(admin, id, "approve").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
		assertThat(statuses("2026-12-22")).containsExactly("WORK", "OFF", "WORK");
		assertThat(statuses("2026-12-23")).containsExactly("OFF", "WORK", "WORK");
		assertThat(statuses("2026-12-29")).containsExactly("OFF", "WORK", "WORK");
	}

	@Test
	void weekdaysOnlyPairWithWeekdaysOfTheSameWeek() throws Exception {
		setOff(ana, "2026-12-22", "2026-12-29");
		setOff(bia, "2026-12-23", "2026-12-30");
		Cookie requester = sessionOf("ana.lima");
		// A quarta, 30, é de outra semana que a terça, 22; o sábado, 19, não se troca por um dia útil; e a quarta, 23,
		// não se troca pelo domingo, 20, em que Bia trabalha e Ana folga.
		for (String[] wrong : new String[][] { { "colleagueDate", "2026-12-30", "2026-12-22" },
				{ "colleagueDate", "2026-12-19", "2026-12-22" }, { "colleagueDate", "2026-12-23", "2026-12-20" } }) {
			mockMvc.perform(write(post(SWAPS), body(bia, wrong[1], wrong[2])).cookie(requester))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors", hasKey(wrong[0])));
		}
		mockMvc.perform(get(SWAPS + "/options?date=2026-12-19").cookie(requester))
			.andExpect(jsonPath("$.colleagues[*].dates[*]").value(contains("2026-12-20", "2026-12-26")));
		request(requester, bia, "2026-12-30", "2026-12-29");
	}

	@Test
	void aSwapEndsWhenOneOfItsDaysStopsBeingAHoliday() throws Exception {
		// Feriado na quarta, 30, em que Bia trabalha. Ana tem folga fixa às quartas, então fica de folga sem ele.
		asAdmin(post("/api/v1/holidays"), "{\"date\": \"2026-12-30\", \"name\": \"Feriado municipal\"}");
		setWork("2026-12-30", bia);
		asAdmin(put("/api/v1/accounts/" + ana.getId()), """
				{"username": "ana.lima", "name": "Ana", "fixedDayOff": "WEDNESDAY"}
				""");
		asAdmin(put("/api/v1/schedule-rules"), "{\"fixedDaysOff\": true}");
		Long id = request(sessionOf("ana.lima"), bia, "2026-12-19", "2026-12-30");

		// Sem o feriado, nenhuma situação de Ana ou Bia muda, mas a troca juntaria um sábado com um dia útil.
		mockMvc.perform(delete("/api/v1/holidays/2026-12-30").header("Origin", ORIGIN).cookie(admin))
			.andExpect(status().isNoContent());
		assertThat(statuses("2026-12-30")).containsExactly("OFF", "WORK", "WORK");
		assertThat(swapStatus(id)).isEqualTo("PENDING_COLLEAGUE");
		perform(sessionOf("bia.reis"), id, "accept").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SWAP_INVALIDATED"));
		assertThat(swapStatus(id)).isEqualTo("INVALIDATED");
	}

	@Test
	void theSameDayOfAPersonIsInOneOpenSwapAtATime() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		Cookie other = sessionOf("caio.luz");
		Long id = request(requester, bia, "2026-12-19", "2026-12-20");

		mockMvc.perform(write(post(SWAPS), body(caio, "2026-12-19", "2026-12-26")).cookie(requester))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors", hasKey("requesterDate")));
		mockMvc.perform(get(SWAPS + "/options?date=2026-12-26").cookie(other))
			.andExpect(jsonPath("$.colleagues").value(empty()));

		perform(requester, id, "cancel").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
		mockMvc.perform(get(SWAPS + "/options?date=2026-12-26").cookie(other))
			.andExpect(jsonPath("$.colleagues[*].name").value(contains("Ana", "Bia")));
	}

	@Test
	void theColleagueOrTheAdminRejectAtTheirStep() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		Cookie colleague = sessionOf("bia.reis");
		Long first = request(requester, bia, "2026-12-19", "2026-12-20");
		perform(colleague, first, "reject").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REJECTED_BY_COLLEAGUE"));
		perform(admin, first, "reject").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SWAP_CHANGED"));

		Long second = request(requester, bia, "2026-12-19", "2026-12-20");
		perform(colleague, second, "accept").andExpect(status().isOk());
		perform(colleague, second, "reject").andExpect(status().isConflict());
		perform(admin, second, "reject").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("REJECTED_BY_ADMIN"));

		assertThat(statuses("2026-12-19")).containsExactly("WORK", "OFF", "OFF");
		assertThat(statuses("2026-12-20")).containsExactly("OFF", "WORK", "OFF");
	}

	@Test
	void aChangeInTheScheduleEndsTheSwap() throws Exception {
		Long id = request(sessionOf("ana.lima"), bia, "2026-12-19", "2026-12-20");
		perform(sessionOf("bia.reis"), id, "accept").andExpect(status().isOk());

		asAdmin(patch("/api/v1/assignments"), "{\"days\": [" + special("2026-12-20", bia, "OFF") + "]}");

		perform(admin, id, "approve").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SWAP_INVALIDATED"));
		mockMvc.perform(get(SWAPS + "?state=closed").cookie(admin))
			.andExpect(jsonPath("$.swaps[*].status").value(contains("INVALIDATED")));
		assertThat(statuses("2026-12-19")).containsExactly("WORK", "OFF", "OFF");
	}

	@Test
	void acceptingChecksTheScheduleAgain() throws Exception {
		Long id = request(sessionOf("ana.lima"), bia, "2026-12-19", "2026-12-20");
		// Uma mudança que não passou pelo sistema, como a de um backup restaurado.
		jdbc.update("update assignment set status = 'VACATION' where employee_id = ? and date = '2026-12-20'",
				id(bia));

		perform(sessionOf("bia.reis"), id, "accept").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SWAP_INVALIDATED"));
		assertThat(swapStatus(id)).isEqualTo("INVALIDATED");
	}

	@Test
	void aSwapEndsWhenOneOfItsDaysArrives() throws Exception {
		Long id = request(sessionOf("ana.lima"), bia, "2026-12-19", "2026-12-20");
		clock.set(Instant.parse("2026-12-19T12:00:00Z"));
		Cookie colleague = sessionOf("bia.reis");

		mockMvc.perform(get(SWAPS).cookie(colleague)).andExpect(jsonPath("$.swaps").value(empty()));
		mockMvc.perform(get(SWAPS + "?state=closed").cookie(colleague))
			.andExpect(jsonPath("$.swaps[0].status").value("INVALIDATED"))
			.andExpect(jsonPath("$.swaps[0].actions").value(empty()));
		perform(colleague, id, "accept").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SWAP_INVALIDATED"));
		assertThat(swapStatus(id)).isEqualTo("INVALIDATED");
	}

	@Test
	void deactivatingAPersonEndsTheirOpenSwaps() throws Exception {
		Long id = request(sessionOf("ana.lima"), bia, "2026-12-19", "2026-12-20");
		asAdmin(post("/api/v1/accounts/" + bia.getId() + "/deactivate"), "");
		assertThat(swapStatus(id)).isEqualTo("INVALIDATED");
	}

	@Test
	void simultaneousApprovalsChangeTheScheduleOnce() throws Exception {
		createAdmin("outro.admin");
		List<Cookie> admins = List.of(admin, sessionOf("outro.admin"));
		Long id = request(sessionOf("ana.lima"), bia, "2026-12-19", "2026-12-20");
		perform(sessionOf("bia.reis"), id, "accept").andExpect(status().isOk());

		var start = new CyclicBarrier(2);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var results = admins.stream().map(session -> executor.submit(() -> {
				start.await();
				return perform(session, id, "approve").andReturn().getResponse().getStatus();
			})).toList();
			assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(200, 409);
		}
		assertThat(statuses("2026-12-19")).containsExactly("OFF", "WORK", "OFF");
		assertThat(jdbc.queryForObject("select count(*) from change_log", Integer.class)).isOne();
	}

	@Test
	void rejectsAnUnknownListState() throws Exception {
		mockMvc.perform(get(SWAPS + "?state=all").cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors", hasKey("state")));
	}

	private Long request(Cookie session, Account colleague, String requesterDate, String colleagueDate)
			throws Exception {
		String json = mockMvc
			.perform(write(post(SWAPS), body(colleague, requesterDate, colleagueDate)).cookie(session))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return ((Number) JsonPath.read(json, "$.id")).longValue();
	}

	private ResultActions perform(Cookie session, Long id, String action) throws Exception {
		return mockMvc.perform(write(post(path(id, action)), "").cookie(session));
	}

	private ResultActions onlyOpenSwap(Cookie session) throws Exception {
		return mockMvc.perform(get(SWAPS).cookie(session))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.swaps.length()").value(1));
	}

	private static String path(Long id, String action) {
		return SWAPS + "/" + id + "/" + action;
	}

	private static String body(Account colleague, String requesterDate, String colleagueDate) {
		return """
				{"colleagueId": %d, "requesterDate": "%s", "colleagueDate": "%s"}
				""".formatted(id(colleague), requesterDate, colleagueDate);
	}

	private void setWork(String date, Account... people) throws Exception {
		asAdmin(patch("/api/v1/assignments"), "{\"days\": [" + special(date,
				Arrays.stream(people).flatMap(person -> Stream.of(person, "WORK")).toArray()) + "]}");
	}

	private String special(String date, Object... peopleAndStatuses) {
		StringBuilder assignments = new StringBuilder();
		for (int i = 0; i < peopleAndStatuses.length; i += 2) {
			if (i > 0) {
				assignments.append(", ");
			}
			assignments.append("{\"employeeId\": %d, \"status\": \"%s\"}"
				.formatted(id((Account) peopleAndStatuses[i]), peopleAndStatuses[i + 1]));
		}
		int version = jdbc.queryForObject("select version from schedule_day where date = ?::date", Integer.class,
				date);
		return "{\"date\": \"%s\", \"version\": %d, \"assignments\": [%s]}".formatted(date, version, assignments);
	}

	/** Folga em dias úteis, sem passar pela API, que não teria como mudar só a situação. */
	private void setOff(Account person, String... dates) {
		for (String date : dates) {
			jdbc.update("update assignment set status = 'OFF' where employee_id = ? and date = ?::date", id(person),
					date);
		}
	}

	private void asAdmin(MockHttpServletRequestBuilder request, String body) throws Exception {
		mockMvc.perform(write(request, body).cookie(admin)).andExpect(status().is2xxSuccessful());
	}

	/** Situações de Ana, Bia e Caio, nessa ordem. */
	private List<String> statuses(String date) {
		return jdbc.queryForList("select a.status from assignment a join employee e on e.id = a.employee_id "
				+ "where a.date = ?::date order by e.name", String.class, date);
	}

	private ResultActions list(String query) throws Exception {
		return mockMvc.perform(get(SWAPS + query).cookie(admin));
	}

	private String swapStatus(Long id) {
		return jdbc.queryForObject("select status from swap_request where id = ?", String.class, id);
	}

	private static Long id(Account account) {
		return account.getEmployee().getId();
	}

}
