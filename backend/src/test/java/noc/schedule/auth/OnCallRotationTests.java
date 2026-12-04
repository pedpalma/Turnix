package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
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
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class OnCallRotationTests extends AuthTestSupport {

	private static final String ROTATION = "/api/v1/on-call/rotation";

	private Cookie admin;

	private Account ana;

	private Account bia;

	private Account caio;

	@BeforeEach
	void enterAsAdmin() throws Exception {
		createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		bia = createEmployee("bia.reis", "Bia");
		caio = createEmployee("caio.melo", "Caio");
		jdbc.update("update employee set start_date = '2026-01-01'");
		// Quinta-feira.
		goTo("2026-12-17");
	}

	@Test
	void onlyAdminsReachTheRoutes() throws Exception {
		createFirstAccessEmployee("davi.luz", "Davi");
		Cookie employee = sessionOf("ana.lima");
		Cookie firstAccess = sessionOf("davi.luz");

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
		return List.of(get(ROTATION), write(put(ROTATION), "{}"));
	}

	@Test
	void startsEmptyWithTheWholeTeamAvailable() throws Exception {
		rotation().andExpect(jsonPath("$.turns").value(empty()))
			.andExpect(jsonPath("$.available[*].name").value(contains("Ana", "Bia", "Caio")));
	}

	@Test
	void givesAWeekToEachPersonFromNextMonday() throws Exception {
		change(bia, ana).andExpect(status().isOk())
			.andExpect(jsonPath("$.changesFrom").value("2026-12-21"))
			.andExpect(jsonPath("$.turns[*].name").value(contains("Bia", "Ana")))
			.andExpect(jsonPath("$.turns[*].nextWeek").value(contains("2026-12-21", "2026-12-28")))
			.andExpect(jsonPath("$.available[*].name").value(contains("Caio")));
	}

	// Três pessoas em sequência, com a virada do ano no meio.
	@ParameterizedTest
	@CsvSource({ "2026-12-20, Ana, Bia, Caio, 2026-12-21", "2026-12-21, Bia, Caio, Ana, 2026-12-28",
			"2026-12-27, Bia, Caio, Ana, 2026-12-28", "2026-12-28, Caio, Ana, Bia, 2027-01-04",
			"2027-01-04, Ana, Bia, Caio, 2027-01-11", "2027-12-20, Caio, Ana, Bia, 2027-12-27" })
	void theOrderFollowsTheWeeks(String today, String first, String second, String third, String nextWeek)
			throws Exception {
		change(ana, bia, caio);

		goTo(today);

		rotation().andExpect(jsonPath("$.turns[*].name").value(contains(first, second, third)))
			.andExpect(jsonPath("$.turns[0].nextWeek").value(nextWeek));
	}

	@Test
	void aNewOrderReplacesTheOldOne() throws Exception {
		change(ana, bia);
		change(bia, ana).andExpect(status().isOk());
		change(caio, bia, ana).andExpect(status().isOk());

		rotation().andExpect(jsonPath("$.turns[*].name").value(contains("Caio", "Bia", "Ana")))
			.andExpect(jsonPath("$.turns[*].nextWeek").value(contains("2026-12-21", "2026-12-28", "2027-01-04")));
	}

	@Test
	void refusesAnInvalidOrder() throws Exception {
		change(ana, bia);
		long unknown = 999;

		for (String body : List.of("{}", "{\"employeeIds\": []}")) {
			mockMvc.perform(write(put(ROTATION), body).cookie(admin))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.employeeIds").value("Deixe pelo menos uma pessoa no plantão."));
		}
		change(ana, ana).andExpect(status().isBadRequest());
		for (String ids : List.of("[%d]".formatted(unknown), "[null]")) {
			send(seen(), ids).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("NOT_ON_TEAM"));
		}
		rotation().andExpect(jsonPath("$.turns[*].name").value(contains("Ana", "Bia")));
	}

	@Test
	void refusesAChangeMadeOverAnOutdatedOrder() throws Exception {
		change(ana, bia, caio);
		String seen = seen();

		// A semana vira, e a vez de Ana começa.
		goTo("2026-12-21");
		change(seen, ana, caio, bia).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ROTATION_CHANGED"));
		change("null", ana, caio, bia).andExpect(status().isConflict());

		// Outro admin muda antes.
		seen = seen();
		change(seen, caio, bia, ana).andExpect(status().isOk());
		change(seen, bia, ana, caio).andExpect(status().isConflict());
		rotation().andExpect(jsonPath("$.turns[*].name").value(contains("Caio", "Bia", "Ana")));
	}

	@Test
	void whoLeavesTheTeamLeavesTheRotation() throws Exception {
		change(ana, bia, caio);
		goTo("2026-12-21");

		deactivate(caio).andExpect(status().isOk());

		rotation().andExpect(jsonPath("$.turns[*].name").value(contains("Bia", "Ana")))
			.andExpect(jsonPath("$.turns[*].nextWeek").value(contains("2026-12-28", "2027-01-04")))
			.andExpect(jsonPath("$.available").value(empty()));
		change(bia, caio).andExpect(status().isConflict());

		mockMvc.perform(write(post("/api/v1/accounts/" + caio.getId() + "/reactivate"), "").cookie(admin));
		rotation().andExpect(jsonPath("$.turns[*].name").value(contains("Bia", "Ana")))
			.andExpect(jsonPath("$.available[*].name").value(contains("Caio")));
	}

	@Test
	void theOnlyPersonOnCallCannotBeDeactivated() throws Exception {
		change(ana);

		deactivate(ana).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("LAST_ON_CALL"))
			.andExpect(jsonPath("$.detail").value("Esta é a única pessoa no plantão. Inclua outra antes."));
		assertThat(jdbc.queryForObject("select active from account where username = 'ana.lima'", Boolean.class))
			.isTrue();
		deactivate(bia).andExpect(status().isOk());

		change(caio);
		deactivate(ana).andExpect(status().isOk());
	}

	@Test
	void simultaneousChangesNeverLeaveSomeoneInactiveOnCall() throws Exception {
		for (int i = 0; i < 10; i++) {
			jdbc.update("update account set active = true");
			change(bia);
			String seen = seen();
			var start = new CyclicBarrier(2);
			try (var executor = Executors.newFixedThreadPool(2)) {
				var changed = executor.submit(() -> {
					start.await();
					return change(seen, ana, bia);
				});
				var deactivated = executor.submit(() -> {
					start.await();
					return deactivate(ana);
				});
				changed.get();
				deactivated.get().andExpect(status().isOk());
			}
			rotation().andExpect(jsonPath("$.turns[*].name").value(contains("Bia")));
		}
	}

	private void goTo(String date) throws Exception {
		clock.set(Instant.parse(date + "T15:00:00Z"));
		admin = sessionOf("admin");
	}

	private ResultActions rotation() throws Exception {
		return mockMvc.perform(get(ROTATION).cookie(admin)).andExpect(status().isOk());
	}

	private ResultActions change(Account... order) throws Exception {
		return change(seen(), order);
	}

	private ResultActions change(String seen, Account... order) throws Exception {
		List<Long> ids = Arrays.stream(order).map(account -> account.getEmployee().getId()).toList();
		return send(seen, ids.toString());
	}

	private ResultActions send(String seen, String order) throws Exception {
		return mockMvc.perform(write(put(ROTATION), """
				{"seenEmployeeIds": %s, "employeeIds": %s}
				""".formatted(seen, order)).cookie(admin));
	}

	/** Ordem que a tela mostraria agora. */
	private String seen() throws Exception {
		String response = rotation().andReturn().getResponse().getContentAsString();
		return JsonPath.read(response, "$.turns[*].employeeId").toString();
	}

	private ResultActions deactivate(Account account) throws Exception {
		return mockMvc
			.perform(write(post("/api/v1/accounts/" + account.getId() + "/deactivate"), "").cookie(admin));
	}

}
