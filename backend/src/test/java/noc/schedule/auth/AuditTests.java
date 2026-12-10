package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import noc.schedule.account.Account;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AuditTests extends AuthTestSupport {

	private static final String AUDIT = "/api/v1/audit";

	private static final String BROWSER = "Mozilla/5.0 (Windows NT 10.0) Firefox/140.0";

	private Account admin;

	private Account ana;

	@BeforeEach
	void prepareAccounts() {
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		admin = createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
	}

	@Test
	void onlyAdminsAndHrSeeTheAudit() throws Exception {
		createHr("rh.silva");
		mockMvc.perform(get(AUDIT)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(AUDIT).cookie(sessionOf("ana.lima"))).andExpect(status().isForbidden());
		mockMvc.perform(get(AUDIT).cookie(sessionOf("admin"))).andExpect(status().isOk());
		mockMvc.perform(get(AUDIT).cookie(sessionOf("rh.silva"))).andExpect(status().isOk());
	}

	@Test
	void recordsLoginsWithAddressAndBrowser() throws Exception {
		loginWithBrowser("ana.lima", "wrong-password").andExpect(status().isUnauthorized());
		loginWithBrowser("nobody", "wrong-password").andExpect(status().isUnauthorized());
		Cookie session = loginWithBrowser("ana.lima", PASSWORD).andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getCookie(SessionCookie.NAME);
		mockMvc.perform(write(post("/api/v1/auth/logout"), "").cookie(session)).andExpect(status().isNoContent());

		audit("?account=" + ana.getId())
			.andExpect(jsonPath("$.entries[*].type").value(contains("LOGOUT", "LOGIN_SUCCEEDED", "LOGIN_FAILED")))
			.andExpect(jsonPath("$.entries[0].account.name").value("Ana"))
			.andExpect(jsonPath("$.entries[0].username").value("ana.lima"))
			.andExpect(jsonPath("$.entries[0].ip").value("127.0.0.1"))
			.andExpect(jsonPath("$.entries[1].userAgent").value(BROWSER))
			.andExpect(jsonPath("$.entries[0].createdAt").value("2026-12-17T15:00:00Z"));
		// Um usuário que não existe fica só como foi digitado.
		audit("?type=LOGIN_FAILED").andExpect(jsonPath("$.entries[*].username").value(contains("nobody", "ana.lima")))
			.andExpect(jsonPath("$.entries[0].account").doesNotExist());
	}

	@Test
	void keepsOnlyWhatLooksLikeAUsername() throws Exception {
		jdbc.update("update account set active = false where username = 'ana.lima'");
		login("ana.lima", PASSWORD).andExpect(status().isUnauthorized());
		// Pode ser uma senha digitada no campo do usuário.
		login("Senha#Secreta1", "wrong-password").andExpect(status().isUnauthorized());
		mockMvc.perform(write(post("/api/v1/auth/login"), """
				{"username": "nobody", "password": "wrong-password"}
				""").header("User-Agent", "Teste " + "x".repeat(400))).andExpect(status().isUnauthorized());
		// Um cabeçalho com caracteres de controle fica de fora, mas o registro fica.
		mockMvc.perform(write(post("/api/v1/auth/login"), """
				{"username": "nobody", "password": "wrong-password"}
				""").header("User-Agent", "Teste\u0000")).andExpect(status().isUnauthorized());

		// A conta desativada continua no registro, para o filtro por pessoa.
		audit("?type=LOGIN_FAILED")
			.andExpect(jsonPath("$.entries[3].account.id").value(ana.getId()))
			.andExpect(jsonPath("$.entries[2].account").doesNotExist())
			.andExpect(jsonPath("$.entries[2].username").doesNotExist())
			.andExpect(jsonPath("$.entries[1].userAgent").value("Teste " + "x".repeat(294)))
			.andExpect(jsonPath("$.entries[0].username").value("nobody"))
			.andExpect(jsonPath("$.entries[0].userAgent").doesNotExist());
	}

	@Test
	void recordsWhenTooManyWrongPasswordsBlockTheLogin() throws Exception {
		for (int i = 0; i < AuthService.MAX_FAILURES_PER_USER; i++) {
			login("ana.lima", "wrong-password").andExpect(status().isUnauthorized());
		}
		login("ana.lima", PASSWORD).andExpect(status().isTooManyRequests());

		audit("?type=LOGIN_BLOCKED").andExpect(jsonPath("$.entries[*].username").value(contains("ana.lima")));
		audit("?type=LOGIN_FAILED")
			.andExpect(jsonPath("$.entries.length()").value(AuthService.MAX_FAILURES_PER_USER));
	}

	@Test
	void recordsPasswordChangesAndTheirBlock() throws Exception {
		Cookie session = sessionOf("ana.lima");
		changePassword(session, PASSWORD, "another-password").andExpect(status().isNoContent());
		Cookie again = login("ana.lima", "another-password").andReturn().getResponse().getCookie(SessionCookie.NAME);
		for (int i = 0; i < AuthService.MAX_FAILURES_PER_USER; i++) {
			changePassword(again, "wrong-password", "third-password").andExpect(status().isBadRequest());
		}

		audit("?type=PASSWORD_CHANGED").andExpect(jsonPath("$.entries.length()").value(1));
		audit("?type=PASSWORD_BLOCKED").andExpect(jsonPath("$.entries[*].account.name").value(contains("Ana")));
	}

	@Test
	void recordsDeniedAccessButNotTheFirstAccessStep() throws Exception {
		mockMvc.perform(get("/api/v1/accounts").cookie(sessionOf("ana.lima"))).andExpect(status().isForbidden());
		createFirstAccessEmployee("bia.reis", "Bia");
		mockMvc.perform(get("/api/v1/accounts").cookie(sessionOf("bia.reis"))).andExpect(status().isForbidden());

		audit("?type=ACCESS_DENIED").andExpect(jsonPath("$.entries[*].detail").value(contains("GET /api/v1/accounts")))
			.andExpect(jsonPath("$.entries[0].account.name").value("Ana"));
	}

	@Test
	void recordsCalendarLinksAndSpreadsheets() throws Exception {
		Cookie session = sessionOf("ana.lima");
		for (int i = 0; i < 2; i++) {
			mockMvc.perform(write(post("/api/v1/calendar/link"), "").cookie(session)).andExpect(status().isOk());
		}
		Cookie adminSession = sessionOf("admin");
		mockMvc.perform(write(post("/api/v1/months"), "{\"month\": \"2026-12\"}").cookie(adminSession))
			.andExpect(status().isCreated());
		mockMvc.perform(get("/api/v1/months/2026-12/spreadsheet").cookie(adminSession)).andExpect(status().isOk());

		audit("?account=" + ana.getId() + "&type=CALENDAR_LINK_CREATED")
			.andExpect(jsonPath("$.entries.length()").value(1));
		audit("?account=" + ana.getId() + "&type=CALENDAR_LINK_REPLACED")
			.andExpect(jsonPath("$.entries.length()").value(1));
		audit("?type=SPREADSHEET_EXPORTED").andExpect(jsonPath("$.entries[*].detail").value(contains("2026-12")))
			.andExpect(jsonPath("$.entries[0].account.id").value(admin.getId()));
	}

	@Test
	void filtersByPeriodInSaoPauloTime() throws Exception {
		// 23h30 de 16/12 em São Paulo.
		clock.set(Instant.parse("2026-12-17T02:30:00Z"));
		login("ana.lima", "wrong-password");
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		login("nobody", "wrong-password");

		audit("?type=LOGIN_FAILED&from=2026-12-16&to=2026-12-16")
			.andExpect(jsonPath("$.entries[*].username").value(contains("ana.lima")));
		audit("?type=LOGIN_FAILED&from=2026-12-17").andExpect(jsonPath("$.entries[*].username").value(contains("nobody")));
		audit("?from=2026-12-18&to=2026-12-17").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.to").exists());
		audit("?page=0").andExpect(status().isBadRequest());
	}

	@Test
	void pagesAndKeepsOneYear() throws Exception {
		for (int i = 0; i <= 50; i++) {
			login("nobody", "wrong-password");
			limiter.clear();
		}
		audit("?type=LOGIN_FAILED").andExpect(jsonPath("$.entries.length()").value(50))
			.andExpect(jsonPath("$.hasMore").value(true));
		audit("?type=LOGIN_FAILED&page=2").andExpect(jsonPath("$.entries.length()").value(1))
			.andExpect(jsonPath("$.hasMore").value(false));

		// Um ano e um dia depois, o próximo registro apaga os antigos.
		clock.set(Instant.parse("2027-12-18T15:00:00Z"));
		login("ana.lima", "wrong-password");
		assertThat(jdbc.queryForObject("select count(*) from audit_event", Integer.class)).isEqualTo(1);
	}

	private ResultActions loginWithBrowser(String username, String password) throws Exception {
		return mockMvc.perform(write(post("/api/v1/auth/login"), """
				{"username": "%s", "password": "%s"}
				""".formatted(username, password)).header("User-Agent", BROWSER));
	}

	private ResultActions audit(String query) throws Exception {
		return mockMvc.perform(get(AUDIT + query).cookie(sessionOf("admin")));
	}

}
