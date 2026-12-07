package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class NotificationTests extends AuthTestSupport {

	private static final String NOTIFICATIONS = "/api/v1/notifications";

	private static final String DAYS = "19/12 (sábado) e 20/12 (domingo)";

	private Cookie admin;

	private Account ana;

	private Account bia;

	private Account caio;

	/**
	 * Dezembro publicado e janeiro em rascunho, numa quinta-feira, 17, com dois admins. Ana trabalha no sábado, 19, e
	 * Bia, no domingo, 20. Nos outros fins de semana e feriados, todos folgam.
	 */
	@BeforeEach
	void prepareSchedule() throws Exception {
		createAdmin("admin");
		createAdmin("gerente");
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
		jdbc.execute("delete from notification");
	}

	@Test
	void eachAccountSeesOnlyItsOwn() throws Exception {
		mockMvc.perform(get(NOTIFICATIONS)).andExpect(status().isUnauthorized());
		mockMvc.perform(write(post(NOTIFICATIONS + "/read"), "{\"upTo\": 1}")).andExpect(status().isUnauthorized());
		createFirstAccessEmployee("davi.melo", "Davi");
		mockMvc.perform(get(NOTIFICATIONS).cookie(sessionOf("davi.melo"))).andExpect(status().isForbidden());

		Long own = insert(bia, "Para Bia");
		insert(ana, "Para Ana");
		notifications(sessionOf("bia.reis")).andExpect(jsonPath("$.notifications[*].text").value(contains("Para Bia")));
		mockMvc.perform(write(post(NOTIFICATIONS + "/read"), "{\"upTo\": %d}".formatted(own + 1))
			.cookie(sessionOf("ana.lima"))).andExpect(status().isNoContent());
		notifications(sessionOf("bia.reis")).andExpect(jsonPath("$.unread").value(1));
	}

	@Test
	void aSwapNotifiesEachStep() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		Cookie colleague = sessionOf("bia.reis");
		Long id = request(requester);
		notifications(colleague).andExpect(jsonPath("$.notifications[*].type").value(contains("SWAP_REQUESTED")))
			.andExpect(jsonPath("$.notifications[0].text")
				.value("Ana pede para você trabalhar no dia 19/12 (sábado) e folgar no dia 20/12 (domingo)."))
			.andExpect(jsonPath("$.notifications[0].link").value("/swaps"))
			.andExpect(jsonPath("$.notifications[0].read").value(false))
			.andExpect(jsonPath("$.notifications[0].createdAt").value("2026-12-17T15:00:00Z"))
			.andExpect(jsonPath("$.unread").value(1));
		notifications(requester).andExpect(jsonPath("$.notifications").value(empty()));

		perform(colleague, id, "accept");
		notifications(requester).andExpect(jsonPath("$.notifications[*].text").value(contains(
				"Bia aceitou a troca: você folga no dia 19/12 (sábado) e trabalha no dia 20/12 (domingo), se a "
						+ "gerência aprovar.")));
		for (Cookie session : new Cookie[] { admin, sessionOf("gerente") }) {
			notifications(session).andExpect(jsonPath("$.notifications[*].text")
				.value(contains("Ana e Bia combinaram uma troca dos dias " + DAYS + ", que espera sua aprovação.")));
		}
		notifications(colleague).andExpect(jsonPath("$.notifications").value(hasSize(1)));

		perform(admin, id, "approve");
		notifications(requester).andExpect(jsonPath("$.notifications[*].type")
			.value(contains("SWAP_APPROVED", "SWAP_ACCEPTED")))
			.andExpect(jsonPath("$.notifications[0].text").value(
					"A gerência aprovou a troca com Bia: você folga no dia 19/12 (sábado) e trabalha no dia 20/12 "
							+ "(domingo)."));
		notifications(colleague).andExpect(jsonPath("$.notifications[*].type")
			.value(contains("SWAP_APPROVED", "SWAP_REQUESTED")))
			.andExpect(jsonPath("$.notifications[0].text").value(
					"A gerência aprovou a troca com Ana: você folga no dia 20/12 (domingo) e trabalha no dia 19/12 "
							+ "(sábado)."));
		notifications(admin).andExpect(jsonPath("$.notifications").value(hasSize(1)));
		notifications(sessionOf("caio.luz")).andExpect(jsonPath("$.notifications").value(empty()));
	}

	@Test
	void rejectionsAndCancellationsReachTheOthers() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		Cookie colleague = sessionOf("bia.reis");
		perform(colleague, request(requester), "reject");
		notifications(requester).andExpect(jsonPath("$.notifications[*].text")
			.value(contains("Bia recusou a troca dos dias " + DAYS + ".")));

		perform(requester, request(requester), "cancel");
		notifications(colleague).andExpect(jsonPath("$.notifications[0].type").value("SWAP_CANCELLED"))
			.andExpect(jsonPath("$.notifications[0].text").value("Ana cancelou a troca dos dias " + DAYS + "."));

		Long id = request(requester);
		perform(colleague, id, "accept");
		perform(admin, id, "reject");
		notifications(requester).andExpect(jsonPath("$.notifications[0].text")
			.value("A gerência recusou a troca com Bia, dos dias " + DAYS + "."));
		notifications(colleague).andExpect(jsonPath("$.notifications[0].text")
			.value("A gerência recusou a troca com Ana, dos dias " + DAYS + "."));
	}

	@Test
	void aChangeInThePublishedScheduleNotifiesThePeopleItReaches() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		request(requester);
		setWork("2026-12-26", caio);
		notifications(sessionOf("caio.luz"))
			.andExpect(jsonPath("$.notifications[*].text").value(contains("A gerência mudou sua escala no dia 26/12 "
					+ "(sábado).")))
			.andExpect(jsonPath("$.notifications[0].link").value("/schedule?month=2026-12&day=2026-12-26"));

		// Férias que alcançam o rascunho de janeiro: só os dias de dezembro contam.
		asAdmin(post("/api/v1/assignments/period"), """
				{"employeeId": %d, "status": "VACATION", "firstDate": "2026-12-19", "lastDate": "2027-01-08"}
				""".formatted(id(ana)));
		notifications(requester).andExpect(jsonPath("$.notifications[*].type")
			.value(contains("SCHEDULE_CHANGED", "SWAP_INVALIDATED")))
			.andExpect(jsonPath("$.notifications[0].text")
				.value("A gerência mudou sua escala em 13 dias, de 19/12 a 31/12."))
			.andExpect(jsonPath("$.notifications[0].link").value("/schedule?month=2026-12&day=2026-12-19"))
			.andExpect(jsonPath("$.notifications[1].text")
				.value("A troca com Bia, dos dias " + DAYS + ", deixou de valer porque a escala mudou."));
		notifications(sessionOf("bia.reis")).andExpect(jsonPath("$.notifications[0].text")
			.value("A troca com Ana, dos dias " + DAYS + ", deixou de valer porque a escala mudou."));

		jdbc.execute("delete from notification");
		asAdmin(post("/api/v1/assignments/period"), """
				{"employeeId": %d, "status": "ABSENCE", "firstDate": "2027-01-11", "lastDate": "2027-01-12"}
				""".formatted(id(caio)));
		assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isZero();
	}

	@Test
	void anOnCallChangeNotifiesWhoLeavesAndWhoEnters() throws Exception {
		changeOnCall("2026-12-21", caio);
		changeOnCall("2026-12-21", ana);
		notifications(sessionOf("caio.luz")).andExpect(jsonPath("$.notifications").value(hasSize(2)));
		notifications(sessionOf("ana.lima")).andExpect(jsonPath("$.notifications[*].text")
			.value(contains("A gerência mudou sua escala no dia 21/12 (segunda-feira).")));
		notifications(sessionOf("bia.reis")).andExpect(jsonPath("$.notifications").value(empty()));
	}

	@Test
	void aNewOnCallOrderAndADeactivationNotifyWhoseWeeksChanged() throws Exception {
		asAdmin(put("/api/v1/on-call/rotation"), "{\"seenEmployeeIds\": [], \"employeeIds\": [%d, %d]}"
			.formatted(id(ana), id(bia)));
		notifications(sessionOf("ana.lima")).andExpect(jsonPath("$.notifications[*].text")
			.value(contains("A gerência mudou sua escala em 7 dias, de 21/12 a 27/12.")));
		// Janeiro está em rascunho.
		notifications(sessionOf("bia.reis")).andExpect(jsonPath("$.notifications[*].text")
			.value(contains("A gerência mudou sua escala em 4 dias, de 28/12 a 31/12.")));

		jdbc.execute("delete from notification");
		asAdmin(post("/api/v1/accounts/" + ana.getId() + "/deactivate"), "");
		notifications(sessionOf("bia.reis")).andExpect(jsonPath("$.notifications[*].text")
			.value(contains("A gerência mudou sua escala em 7 dias, de 21/12 a 27/12.")));
		assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isOne();
	}

	@Test
	void aSwapWhoseDayArrivedEndsWithoutNotice() throws Exception {
		request(sessionOf("ana.lima"));
		clock.set(Instant.parse("2026-12-20T15:00:00Z"));
		jdbc.execute("delete from notification");
		admin = sessionOf("admin");
		asAdmin(patch("/api/v1/assignments"), """
				{"days": [{"date": "2026-12-19", "version": %d, "assignments": [{"employeeId": %d, "status": "OFF"}]}]}
				""".formatted(version("2026-12-19"), id(ana)));
		notifications(sessionOf("ana.lima")).andExpect(jsonPath("$.notifications[*].type")
			.value(contains("SCHEDULE_CHANGED")));
		notifications(sessionOf("bia.reis")).andExpect(jsonPath("$.notifications").value(empty()));
		assertThat(jdbc.queryForObject("select status from swap_request", String.class)).isEqualTo("INVALIDATED");
	}

	@Test
	void adminsLearnWhenASwapAwaitingThemEnds() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		Cookie colleague = sessionOf("bia.reis");
		Cookie otherAdmin = sessionOf("gerente");
		// Antes do aceite, a gerência não tem o que saber.
		perform(requester, request(requester), "cancel");
		notifications(admin).andExpect(jsonPath("$.notifications").value(empty()));

		Long cancelled = request(requester);
		perform(colleague, cancelled, "accept");
		perform(requester, cancelled, "cancel");
		for (Cookie session : new Cookie[] { admin, otherAdmin }) {
			notifications(session).andExpect(jsonPath("$.notifications[*].type")
				.value(contains("SWAP_CANCELLED", "SWAP_AWAITING_APPROVAL")))
				.andExpect(jsonPath("$.notifications[0].text").value(
						"Ana cancelou a troca com Bia, dos dias " + DAYS + ", que esperava sua aprovação."));
		}

		jdbc.execute("delete from notification");
		Long changed = request(requester);
		perform(colleague, changed, "accept");
		setWork("2026-12-20", ana);
		for (Cookie session : new Cookie[] { admin, otherAdmin }) {
			notifications(session).andExpect(jsonPath("$.notifications[0].text")
				.value("A troca entre Ana e Bia, dos dias " + DAYS + ", deixou de valer porque a escala mudou."));
		}

		// Quem tentou aprovar já vê o erro; o outro admin é avisado.
		jdbc.execute("delete from notification");
		setWork("2026-12-20", bia);
		jdbc.update("update assignment set status = 'OFF' where employee_id = ? and date = '2026-12-20'", id(ana));
		Long outdated = request(requester);
		perform(colleague, outdated, "accept");
		jdbc.update("update assignment set status = 'OFF' where employee_id = ? and date = '2026-12-19'", id(ana));
		jdbc.execute("delete from notification");
		mockMvc.perform(write(post("/api/v1/swaps/" + outdated + "/approve"), "").cookie(admin))
			.andExpect(status().isConflict());
		notifications(admin).andExpect(jsonPath("$.notifications").value(empty()));
		notifications(otherAdmin).andExpect(jsonPath("$.notifications[*].type").value(contains("SWAP_INVALIDATED")));
		notifications(requester).andExpect(jsonPath("$.notifications[*].type").value(contains("SWAP_INVALIDATED")));
		notifications(colleague).andExpect(jsonPath("$.notifications[*].type").value(contains("SWAP_INVALIDATED")));
	}

	@Test
	void acceptingAnOutdatedSwapWarnsTheOtherPerson() throws Exception {
		Cookie requester = sessionOf("ana.lima");
		Cookie colleague = sessionOf("bia.reis");
		Long id = request(requester);
		jdbc.update("update assignment set status = 'OFF' where employee_id = ? and date = '2026-12-19'", id(ana));
		mockMvc.perform(write(post("/api/v1/swaps/" + id + "/accept"), "").cookie(colleague))
			.andExpect(status().isConflict());
		notifications(requester).andExpect(jsonPath("$.notifications[*].type").value(contains("SWAP_INVALIDATED")));
		notifications(colleague).andExpect(jsonPath("$.notifications[*].type").value(contains("SWAP_REQUESTED")));
	}

	@Test
	void publishingAMonthNotifiesEveryoneElse() throws Exception {
		jdbc.update("update account set active = false where username = 'caio.luz'");
		asAdmin(post("/api/v1/months/2027-01/publish"), "");
		for (String username : new String[] { "ana.lima", "bia.reis", "gerente" }) {
			notifications(sessionOf(username))
				.andExpect(jsonPath("$.notifications[*].text").value(contains("A escala de janeiro de 2027 foi "
						+ "publicada.")))
				.andExpect(jsonPath("$.notifications[0].link").value("/schedule?month=2027-01"));
		}
		notifications(admin).andExpect(jsonPath("$.notifications").value(empty()));
		assertThat(jdbc.queryForObject("select count(*) from notification n join account a on a.id = n.account_id "
				+ "where a.username = 'caio.luz'", Integer.class)).isZero();
	}

	@Test
	void readingKeepsTheNewerOnesUnread() throws Exception {
		Cookie session = sessionOf("bia.reis");
		Long first = insert(bia, "Primeiro");
		insert(bia, "Segundo");
		mockMvc.perform(write(post(NOTIFICATIONS + "/read"), "{}").cookie(session))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.upTo").exists());
		mockMvc.perform(post(NOTIFICATIONS + "/read").cookie(session)).andExpect(status().isForbidden());

		mockMvc.perform(write(post(NOTIFICATIONS + "/read"), "{\"upTo\": %d}".formatted(first)).cookie(session))
			.andExpect(status().isNoContent());
		notifications(session).andExpect(jsonPath("$.notifications[*].text").value(contains("Segundo", "Primeiro")))
			.andExpect(jsonPath("$.notifications[*].read").value(contains(false, true)))
			.andExpect(jsonPath("$.unread").value(1));
	}

	@Test
	void showsTheLatestAndForgetsTheOldOnes() throws Exception {
		Cookie session = sessionOf("bia.reis");
		jdbc.update("insert into notification (account_id, type, text, link, created_at) select ?, 'SWAP_REQUESTED', "
				+ "'Antigo', '/swaps', timestamptz '2026-09-17 14:00:00Z' from generate_series(1, 2)", bia.getId());
		for (int i = 1; i <= 32; i++) {
			insert(bia, "Aviso " + i);
		}
		notifications(session).andExpect(jsonPath("$.notifications").value(hasSize(30)))
			.andExpect(jsonPath("$.notifications[0].text").value("Aviso 32"))
			.andExpect(jsonPath("$.unread").value(32));
		assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isEqualTo(34);

		request(sessionOf("ana.lima"));
		assertThat(jdbc.queryForObject("select count(*) from notification where text = 'Antigo'", Integer.class))
			.isZero();
	}

	private Long request(Cookie session) throws Exception {
		String json = mockMvc
			.perform(write(post("/api/v1/swaps"), """
					{"colleagueId": %d, "requesterDate": "2026-12-19", "colleagueDate": "2026-12-20"}
					""".formatted(id(bia))).cookie(session))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return ((Number) JsonPath.read(json, "$.id")).longValue();
	}

	private void perform(Cookie session, Long id, String action) throws Exception {
		mockMvc.perform(write(post("/api/v1/swaps/" + id + "/" + action), "").cookie(session))
			.andExpect(status().isOk());
	}

	private ResultActions notifications(Cookie session) throws Exception {
		return mockMvc.perform(get(NOTIFICATIONS).cookie(session)).andExpect(status().isOk());
	}

	/** Um aviso criado agora, pelo relógio dos testes. */
	private Long insert(Account account, String text) {
		return jdbc.queryForObject("insert into notification (account_id, type, text, link, created_at) "
				+ "values (?, 'SWAP_REQUESTED', ?, '/swaps', ?) returning id", Long.class, account.getId(), text,
				java.sql.Timestamp.from(clock.instant()));
	}

	private void setWork(String date, Account person) throws Exception {
		asAdmin(patch("/api/v1/assignments"), """
				{"days": [{"date": "%s", "version": %d, "assignments": [{"employeeId": %d, "status": "WORK"}]}]}
				""".formatted(date, version(date), id(person)));
	}

	/** Num dia de semana em que todos trabalham. */
	private void changeOnCall(String date, Account person) throws Exception {
		asAdmin(put("/api/v1/days/" + date), """
				{"version": %d, "onCallEmployeeId": %d, "note": "", "assignments": [{"employeeId": %d, "status": "WORK"},
				{"employeeId": %d, "status": "WORK"}, {"employeeId": %d, "status": "WORK"}]}
				""".formatted(version(date), id(person), id(ana), id(bia), id(caio)));
	}

	private int version(String date) {
		return jdbc.queryForObject("select version from schedule_day where date = ?::date", Integer.class, date);
	}

	private void asAdmin(MockHttpServletRequestBuilder request, String body) throws Exception {
		mockMvc.perform(write(request, body).cookie(admin)).andExpect(status().is2xxSuccessful());
	}

	private static Long id(Account account) {
		return account.getEmployee().getId();
	}

}
