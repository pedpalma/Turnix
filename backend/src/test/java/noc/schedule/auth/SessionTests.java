package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import noc.schedule.account.Account;
import noc.schedule.account.AdminAccountService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SessionTests extends AuthTestSupport {

	@Autowired
	private SessionService sessionService;

	@Autowired
	private AdminAccountService adminAccounts;

	@Test
	void expiresAfterAnHourWithoutUse() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");

		clock.advance(Duration.ofHours(1));

		me(session).andExpect(status().isUnauthorized());
	}

	@Test
	void useRenewsTheDeadlineAndTheCookie() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");
		me(session).andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie"));

		clock.advance(Duration.ofMinutes(59));
		me(session).andExpect(status().isOk())
			.andExpect(header().string("Set-Cookie", containsString("session=" + session.getValue())))
			.andExpect(header().string("Set-Cookie", containsString("Max-Age=3600")));

		clock.advance(Duration.ofMinutes(59));
		me(session).andExpect(status().isOk());
	}

	@Test
	void requestsTheSiteMakesAloneDoNotCountAsUse() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");

		// O sininho consulta a cada minuto, mesmo sem ninguém na frente da tela.
		for (int minute = 0; minute < 59; minute++) {
			clock.advance(Duration.ofMinutes(1));
			mockMvc.perform(get("/api/v1/notifications").cookie(session).header("X-Background-Request", "true"))
				.andExpect(status().isOk())
				.andExpect(header().doesNotExist("Set-Cookie"));
		}
		clock.advance(Duration.ofMinutes(1));

		me(session).andExpect(status().isUnauthorized());
	}

	@Test
	void logoutEndsOnlyTheCurrentSession() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");
		Cookie other = sessionOf("admin");

		mockMvc.perform(post("/api/v1/auth/logout").header("Origin", ORIGIN).cookie(session))
			.andExpect(status().isNoContent())
			.andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));

		me(session).andExpect(status().isUnauthorized());
		me(other).andExpect(status().isOk());
	}

	@Test
	void stopsWorkingWhenTheAccountIsDeactivated() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");

		jdbc.update("update account set active = false");

		me(session).andExpect(status().isUnauthorized());
	}

	@Test
	void isNotOpenedIfThePasswordChangedAfterBeingVerified() {
		Account account = createAdmin("admin");
		String verifiedHash = account.getPasswordHash();
		jdbc.update("update account set password_hash = 'changed'");

		assertThat(sessionService.open(account.getId(), verifiedHash)).isEmpty();
	}

	@Test
	void loginAndPasswordResetAtTheSameTimeDoNotDeadlock() throws Exception {
		Account account = createAdmin("admin");
		try (var executor = Executors.newFixedThreadPool(2)) {
			for (int i = 0; i < 20; i++) {
				String hash = accounts.findByUsername("admin").orElseThrow().getPasswordHash();
				sessionService.open(account.getId(), hash);
				clock.advance(Duration.ofDays(31));
				var start = new CyclicBarrier(2);
				var login = executor.submit(() -> {
					start.await();
					return sessionService.open(account.getId(), hash);
				});
				var reset = executor.submit(() -> {
					start.await();
					return adminAccounts.resetPassword("admin");
				});
				login.get();
				reset.get();

				assertThat(jdbc.queryForObject("select count(*) from session", Integer.class)).isZero();
			}
		}
	}

	@Test
	void loginRemovesExpiredSessionsOfTheAccount() throws Exception {
		createAdmin("admin");
		sessionOf("admin");
		clock.advance(Duration.ofDays(31));

		sessionOf("admin");

		assertThat(jdbc.queryForObject("select count(*) from session", Integer.class)).isEqualTo(1);
	}

}
