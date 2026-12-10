package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class AccountManagementTests extends AuthTestSupport {

	private static final String ACCOUNTS = "/api/v1/accounts";

	private long adminId;

	private Cookie admin;

	@BeforeEach
	void enterAsAdmin() throws Exception {
		adminId = createAdmin("admin").getId();
		admin = sessionOf("admin");
	}

	@Test
	void onlyAdminsReachTheRoutes() throws Exception {
		createEmployee("ana.lima", "Ana");
		createFirstAccessEmployee("bia.reis", "Bia");
		jdbc.update("insert into account (username, password_hash, role, active, must_change_password) "
				+ "select 'new.admin', password_hash, 'ADMIN', true, true from account where username = 'admin'");
		Cookie employee = sessionOf("ana.lima");

		for (MockHttpServletRequestBuilder request : everyRoute()) {
			mockMvc.perform(request).andExpect(status().isUnauthorized());
		}
		for (MockHttpServletRequestBuilder request : everyRoute()) {
			mockMvc.perform(request.cookie(employee))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		}
		for (String username : List.of("bia.reis", "new.admin")) {
			Cookie firstAccess = sessionOf(username);
			for (MockHttpServletRequestBuilder request : everyRoute()) {
				mockMvc.perform(request.cookie(firstAccess))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
			}
		}
		assertThat(count("account where active")).isEqualTo(4);
	}

	private List<MockHttpServletRequestBuilder> everyRoute() {
		return List.of(get(ACCOUNTS), write(post(ACCOUNTS), "{}"), write(put(ACCOUNTS + "/" + adminId), "{}"),
				write(post(ACCOUNTS + "/" + adminId + "/password"), "{}"),
				write(post(ACCOUNTS + "/" + adminId + "/deactivate"), ""),
				write(post(ACCOUNTS + "/" + adminId + "/reactivate"), ""));
	}

	@Test
	void listsActiveAccountsFirstWithoutPasswords() throws Exception {
		createEmployee("bia.reis", "Bia");
		long anaId = createEmployee("ana.lima", "Ana").getId();
		createEmployee("caio.melo", "caio");
		jdbc.update("update account set active = false where id = ?", anaId);

		mockMvc.perform(get(ACCOUNTS).cookie(admin))
			.andExpect(status().isOk())
			.andExpect(header().string("Cache-Control", containsString("no-store")))
			.andExpect(jsonPath("$[*].username").value(contains("admin", "bia.reis", "caio.melo", "ana.lima")))
			.andExpect(jsonPath("$[3].active").value(false))
			.andExpect(content().string(not(containsString("$2a$"))));
	}

	@Test
	void createsAnEmployeeWhoCreatesTheirOwnPassword() throws Exception {
		String response = create("""
				{"role": "EMPLOYEE", "username": " Ana.Lima ", "name": "  Ana   Lima "}
				""").andExpect(status().isCreated())
			.andExpect(jsonPath("$.account.username").value("ana.lima"))
			.andExpect(jsonPath("$.account.name").value("Ana Lima"))
			.andExpect(jsonPath("$.account.active").value(true))
			.andExpect(jsonPath("$.account.mustChangePassword").value(true))
			.andExpect(jsonPath("$.provisionalPassword").value(matchesPattern("(\\w{4}-){2}\\w{4}")))
			.andReturn()
			.getResponse()
			.getContentAsString();
		String password = JsonPath.read(response, "$.provisionalPassword");

		Cookie session = login("ana.lima", password).andExpect(status().isOk())
			.andExpect(jsonPath("$.mustChangePassword").value(true))
			.andReturn()
			.getResponse()
			.getCookie(SessionCookie.NAME);
		changePassword(session, null, PASSWORD).andExpect(status().isNoContent());
		me(session).andExpect(jsonPath("$.mustChangePassword").value(false));
	}

	@Test
	void theTeamPeriodFollowsTheDateInSaoPaulo() throws Exception {
		clock.set(Instant.parse("2027-02-01T01:00:00Z"));
		admin = sessionOf("admin");

		create(employeeJson("ana.lima", "Ana")).andExpect(status().isCreated());
		long id = accounts.findByUsername("ana.lima").orElseThrow().getId();
		act(id, "deactivate", "").andExpect(status().isOk());

		assertThat(jdbc.queryForObject("select start_date from employee", LocalDate.class))
			.isEqualTo("2027-01-31");
		assertThat(endDate()).isEqualTo("2027-01-31");
	}

	@Test
	void createsAnAdminWithTheChosenPassword() throws Exception {
		create("""
				{"role": "ADMIN", "username": "other.admin", "provisionalPassword": " chosen-password "}
				""").andExpect(status().isCreated())
			.andExpect(jsonPath("$.account.name").isEmpty())
			.andExpect(jsonPath("$.provisionalPassword").value("chosen-password"));

		login("other.admin", "chosen-password").andExpect(status().isOk());
		assertThat(count("employee")).isZero();
	}

	@Test
	void pointsOutEveryInvalidFieldAtOnce() throws Exception {
		create("{}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.errors.role").value("Escolha o tipo da conta."))
			.andExpect(jsonPath("$.errors.username").value("Informe o usuário."));
		create("""
				{"role": "EMPLOYEE", "username": "josé", "name": " ", "provisionalPassword": "short"}
				""").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.username").value(startsWith("Use letras sem acento")))
			.andExpect(jsonPath("$.errors.name").value("Informe o nome."))
			.andExpect(jsonPath("$.errors.provisionalPassword").value("Use pelo menos 8 caracteres."));
		create("""
				{"role": "ADMIN", "username": "other.admin", "name": "Ana"}
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.name").exists());
		assertThat(count("account")).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(strings = { "\"\"", "\"BOSS\"", "0" })
	void refusesAnUnknownRole(String role) throws Exception {
		create("{\"role\": %s, \"username\": \"\"}".formatted(role)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.role").exists())
			.andExpect(jsonPath("$.errors.username").exists());
	}

	@Test
	void refusesValuesThatDoNotFitTheDatabase() throws Exception {
		create("""
				{"role": "EMPLOYEE", "username": "%s", "name": "%s", "provisionalPassword": "%s"}
				""".formatted("a".repeat(61), "A".repeat(61), "é".repeat(37))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.username").value("O usuário é longo demais."))
			.andExpect(jsonPath("$.errors.name").value("O nome é longo demais."))
			.andExpect(jsonPath("$.errors.provisionalPassword").value("A senha é longa demais."));
	}

	@ParameterizedTest
	@ValueSource(strings = { "An\\u0000a", "An\\u200ba" })
	void refusesInvisibleCharactersInTheName(String name) throws Exception {
		create(employeeJson("ana.lima", name)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").exists());
	}

	@ParameterizedTest
	@CsvSource({ "ANA.LIMA, Outra, username", "outra.pessoa, josé, name", "outra.pessoa, JOSE\\u0301, name" })
	void refusesAUsernameOrNameInUse(String username, String name, String field) throws Exception {
		createEmployee("ana.lima", "José");

		create(employeeJson(username, name)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.length()").value(1))
			.andExpect(jsonPath("$.errors." + field).exists());
	}

	@Test
	void updatesTheUsernameAndTheNameWithoutEndingTheSession() throws Exception {
		long id = createEmployee("ana.lima", "ana").getId();
		Cookie session = sessionOf("ana.lima");

		update(id, employeeJson("ana.souza", "Ana")).andExpect(status().isOk())
			.andExpect(jsonPath("$.username").value("ana.souza"))
			.andExpect(jsonPath("$.name").value("Ana"));

		me(session).andExpect(jsonPath("$.username").value("ana.souza")).andExpect(jsonPath("$.name").value("Ana"));
		login("ana.lima", PASSWORD).andExpect(status().isUnauthorized());
		login("ana.souza", PASSWORD).andExpect(status().isOk());
	}

	@Test
	void refusesAnUpdateToValuesInUse() throws Exception {
		long id = createEmployee("ana.lima", "Ana").getId();
		createEmployee("bia.reis", "Bia");

		update(id, employeeJson("bia.reis", "bia")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.username").value("O usuário bia.reis já existe."))
			.andExpect(jsonPath("$.errors.name").value(startsWith("Já existe Bia.")));
	}

	@Test
	void updatesOnlyTheUsernameOfAnAdmin() throws Exception {
		update(adminId, "{\"username\": \"boss\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.username").value("boss"));
		update(adminId, "{\"username\": \"boss\", \"name\": \"Ana\"}").andExpect(status().isBadRequest());
	}

	@Test
	void resetsThePasswordAndEndsTheSessions() throws Exception {
		long id = createEmployee("ana.lima", "Ana").getId();
		Cookie session = sessionOf("ana.lima");

		String response = act(id, "password", "").andExpect(status().isOk())
			.andExpect(jsonPath("$.account.name").value("Ana"))
			.andExpect(jsonPath("$.account.mustChangePassword").value(true))
			.andReturn()
			.getResponse()
			.getContentAsString();

		me(session).andExpect(status().isUnauthorized());
		login("ana.lima", PASSWORD).andExpect(status().isUnauthorized());
		login("ana.lima", JsonPath.read(response, "$.provisionalPassword")).andExpect(status().isOk());

		act(id, "password", "{\"provisionalPassword\": \"chosen-password\"}").andExpect(status().isOk());
		login("ana.lima", "chosen-password").andExpect(status().isOk());
		act(id, "password", "{\"provisionalPassword\": \"short\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.provisionalPassword").exists());
	}

	@Test
	void deactivatesAndReactivatesAnEmployee() throws Exception {
		long id = createEmployee("ana.lima", "Ana").getId();
		jdbc.update("update employee set start_date = ?", LocalDate.now(clock).minusDays(10));
		Cookie session = sessionOf("ana.lima");

		act(id, "deactivate", "").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
		LocalDate lastDay = LocalDate.now(clock);
		assertThat(endDate()).isEqualTo(lastDay);
		me(session).andExpect(status().isUnauthorized());
		login("ana.lima", PASSWORD).andExpect(status().isUnauthorized());
		act(id, "password", "{}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ACCOUNT_INACTIVE"));

		clock.advance(Duration.ofDays(2));
		// A sessão termina depois de uma hora sem uso.
		admin = sessionOf("admin");
		act(id, "deactivate", "").andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Ana"));
		assertThat(endDate()).isEqualTo(lastDay);

		act(id, "reactivate", "").andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
		act(id, "reactivate", "").andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Ana"));
		assertThat(endDate()).isNull();
		me(session).andExpect(status().isUnauthorized());
		login("ana.lima", PASSWORD).andExpect(status().isOk());
	}

	@Test
	void anAdminCannotResetOrDeactivateTheirOwnAccount() throws Exception {
		createAdmin("other.admin");

		for (String action : List.of("password", "deactivate")) {
			act(adminId, action, "{}").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
		}
		me(admin).andExpect(status().isOk());
	}

	@Test
	void unknownAccountsAreNotFound() throws Exception {
		update(999, employeeJson("ana.lima", "Ana")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Conta não encontrada."));
		for (String action : List.of("password", "deactivate", "reactivate")) {
			act(999, action, "{}").andExpect(status().isNotFound());
		}
		mockMvc.perform(write(post(ACCOUNTS + "/abc/deactivate"), "").cookie(admin))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void twoAdminsCannotDeactivateEachOther() throws Exception {
		Account other = createAdmin("other.admin");
		for (int i = 0; i < 10; i++) {
			jdbc.update("update account set active = true");
			Cookie first = sessionOf("admin");
			Cookie second = sessionOf("other.admin");

			atTheSameTime(() -> act(first, other.getId(), "deactivate", "{}"),
					() -> act(second, adminId, "deactivate", "{}"));

			assertThat(count("account where active")).isEqualTo(1);
		}
	}

	@Test
	void simultaneousCreationsDoNotRepeatTheName() throws Exception {
		for (int i = 0; i < 10; i++) {
			String name = "Ana " + i;
			String first = employeeJson("ana.lima" + i, name);
			String second = employeeJson("ana.souza" + i, name.toUpperCase());

			List<Integer> statuses = atTheSameTime(() -> create(first), () -> create(second));

			assertThat(statuses).containsExactlyInAnyOrder(201, 400);
		}
	}

	@Test
	void aRequestThatWaitedItsTurnFailsIfTheAdminLostAccess() throws Exception {
		long otherId = createAdmin("other.admin").getId();
		Cookie other = sessionOf("other.admin");
		List<MockHttpServletRequestBuilder> writes = List.of(
				write(post(ACCOUNTS), "{\"role\": \"ADMIN\", \"username\": \"late.admin\"}"),
				write(post(ACCOUNTS + "/" + adminId + "/deactivate"), ""),
				write(put("/api/v1/on-call/rotation"), "{}"), write(post("/api/v1/holidays"), "{}"),
				write(delete("/api/v1/holidays/2027-02-09"), ""),
				write(post("/api/v1/months"), "{\"month\": \"2027-01\"}"),
				write(post("/api/v1/months/2027-01/publish"), ""));
		try (var executor = Executors.newFixedThreadPool(writes.size())) {
			var results = transaction.execute(status -> {
				accounts.lockChanges();
				var pending = writes.stream()
					.map(request -> executor.submit(() -> mockMvc.perform(request.cookie(other))))
					.toList();
				waitForBlockedRequests(writes.size());
				jdbc.update("delete from session where account_id = ?", otherId);
				return pending;
			});
			for (var result : results) {
				result.get().andExpect(status().isUnauthorized());
			}
		}
		assertThat(count("account where active")).isEqualTo(2);
	}

	private void waitForBlockedRequests(int expected) {
		long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
		while (count("pg_locks where locktype = 'advisory' and not granted") < expected) {
			assertThat(System.nanoTime()).as("pedidos à espera da trava").isLessThan(deadline);
			Thread.onSpinWait();
		}
	}

	private static List<Integer> atTheSameTime(Callable<ResultActions> first, Callable<ResultActions> second)
			throws Exception {
		var start = new CyclicBarrier(2);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var results = List.of(first, second).stream().map(call -> executor.submit(() -> {
				start.await();
				return call.call().andReturn().getResponse().getStatus();
			})).toList();
			return List.of(results.get(0).get(), results.get(1).get());
		}
	}

	private ResultActions create(String json) throws Exception {
		return mockMvc.perform(write(post(ACCOUNTS), json).cookie(admin));
	}

	private ResultActions update(long id, String json) throws Exception {
		return mockMvc.perform(write(put(ACCOUNTS + "/" + id), json).cookie(admin));
	}

	private ResultActions act(long id, String action, String json) throws Exception {
		return act(admin, id, action, json);
	}

	private ResultActions act(Cookie session, long id, String action, String json) throws Exception {
		return mockMvc.perform(write(post(ACCOUNTS + "/" + id + "/" + action), json).cookie(session));
	}

	private static String employeeJson(String username, String name) {
		return """
				{"role": "EMPLOYEE", "username": "%s", "name": "%s"}
				""".formatted(username, name);
	}

	private LocalDate endDate() {
		return jdbc.queryForObject("select end_date from employee", LocalDate.class);
	}

	private int count(String from) {
		return jdbc.queryForObject("select count(*) from " + from, Integer.class);
	}

}
