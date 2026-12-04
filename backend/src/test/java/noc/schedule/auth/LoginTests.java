package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class LoginTests extends AuthTestSupport {

	@Test
	void opensASessionInAProtectedCookie() throws Exception {
		createEmployee("ana.lima", "Ana");

		login("ana.lima", PASSWORD).andExpect(status().isOk())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.employeeId").isNumber())
			.andExpect(jsonPath("$.username").value("ana.lima"))
			.andExpect(jsonPath("$.name").value("Ana"))
			.andExpect(jsonPath("$.role").value("EMPLOYEE"))
			.andExpect(jsonPath("$.mustChangePassword").value(false))
			.andExpect(header().string("Set-Cookie", allOf(containsString("HttpOnly"), containsString("Secure"),
					containsString("SameSite=Lax"), containsString("Path=/api"), containsString("Max-Age=2592000"))));
	}

	@Test
	void ignoresCaseAndSpacesAroundTheUsername() throws Exception {
		createAdmin("admin");

		login(" Admin ", PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.name").isEmpty())
			.andExpect(jsonPath("$.employeeId").isEmpty());
	}

	@Test
	void storesOnlyTheHashOfTheToken() throws Exception {
		createAdmin("admin");

		String token = sessionOf("admin").getValue();

		byte[] stored = jdbc.queryForObject("select token_hash from session", byte[].class);
		assertThat(stored).hasSize(32).isNotEqualTo(token.getBytes());
	}

	@Test
	void answersTheSameForWrongPasswordUnknownUserAndInactiveAccount() throws Exception {
		createAdmin("admin");
		createAdmin("inactive");
		jdbc.update("update account set active = false where username = 'inactive'");

		String wrongPassword = rejected("admin", "wrong-password");
		String unknownUser = rejected("nobody", PASSWORD);
		String inactive = rejected("inactive", PASSWORD);

		assertThat(unknownUser).isEqualTo(wrongPassword);
		assertThat(inactive).isEqualTo(wrongPassword);
	}

	private String rejected(String username, String password) throws Exception {
		return login(username, password).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
			.andExpect(header().doesNotExist("Set-Cookie"))
			.andReturn()
			.getResponse()
			.getContentAsString();
	}

	@Test
	void explainsWhichFieldsAreMissing() throws Exception {
		login("", "").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.errors.username").value("Informe o usuário."))
			.andExpect(jsonPath("$.errors.password").value("Informe a senha."));
	}

	@Test
	void rejectsMalformedJsonWithAMessageInPortuguese() throws Exception {
		mockMvc.perform(write(post("/api/v1/auth/login"), "{"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Não foi possível entender o pedido."));
	}

	@Test
	void blocksTheUserAfterFiveFailuresEvenWithTheRightPassword() throws Exception {
		createAdmin("admin");
		createAdmin("other");
		fail("admin", 5);

		login("admin", PASSWORD).andExpect(status().isTooManyRequests())
			.andExpect(header().string("Retry-After", "900"))
			.andExpect(jsonPath("$.detail").value("Muitas tentativas. Tente de novo em 15 minutos."));
		login("other", PASSWORD).andExpect(status().isOk());

		clock.advance(Duration.ofMinutes(15));
		login("admin", PASSWORD).andExpect(status().isOk());
	}

	@Test
	void forgetsFailuresAfterASuccessfulLogin() throws Exception {
		createAdmin("admin");
		fail("admin", 4);
		login("admin", PASSWORD).andExpect(status().isOk());

		fail("admin", 4);
		login("admin", PASSWORD).andExpect(status().isOk());
	}

	@Test
	void forgetsFailuresOlderThanFifteenMinutes() throws Exception {
		createAdmin("admin");
		fail("admin", 4);
		clock.advance(Duration.ofMinutes(15));

		fail("admin", 1);
		login("admin", PASSWORD).andExpect(status().isOk());
	}

	@Test
	void countsAttemptsWithImpossibleUsernames() throws Exception {
		fail("a\\u0000b", 5);

		login("a\\u0000b", "wrong-password").andExpect(status().isTooManyRequests());
	}

	@Test
	void blocksAnAddressThatTriesManyUsers() throws Exception {
		createAdmin("admin");
		for (int i = 0; i < AuthService.MAX_FAILURES_PER_IP; i++) {
			login("user" + i, "wrong-password").andExpect(status().isUnauthorized());
		}

		login("admin", PASSWORD).andExpect(status().isTooManyRequests());
	}

	@Test
	void simultaneousAttemptsDoNotExceedTheLimit() throws Exception {
		createAdmin("admin");

		try (var executor = Executors.newFixedThreadPool(10)) {
			Callable<Integer> attempt = () -> login("admin", "wrong-password").andReturn().getResponse().getStatus();
			var results = executor.invokeAll(IntStream.range(0, 20).mapToObj(i -> attempt).toList());

			long checked = 0;
			for (var result : results) {
				checked += result.get() == 401 ? 1 : 0;
			}
			assertThat(checked).isEqualTo(5);
		}
	}

	private void fail(String username, int times) throws Exception {
		for (int i = 0; i < times; i++) {
			login(username, "wrong-password").andExpect(status().isUnauthorized());
		}
	}

}
