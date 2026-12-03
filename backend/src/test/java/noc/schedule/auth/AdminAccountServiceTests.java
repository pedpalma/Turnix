package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import noc.schedule.account.AdminAccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

class AdminAccountServiceTests extends AuthTestSupport {

	@Autowired
	private AdminAccountService service;

	@Test
	void createsAnAdminInFirstAccess() throws Exception {
		String password = service.create("Admin");

		assertThat(password).matches("([a-hj-km-np-z2-9]{4}-){2}[a-hj-km-np-z2-9]{4}");
		login("admin", password).andExpect(status().isOk())
			.andExpect(jsonPath("$.role").value("ADMIN"))
			.andExpect(jsonPath("$.mustChangePassword").value(true));
	}

	@Test
	void refusesAUsernameInUse() {
		service.create("admin");

		assertThatIllegalArgumentException().isThrownBy(() -> service.create("ADMIN"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "ana lima", "josé", ".ana", "ana..lima", "ana." })
	void refusesAnInvalidUsername(String username) {
		assertThatIllegalArgumentException().isThrownBy(() -> service.create(username));
	}

	@Test
	void resetsThePasswordAndEndsTheSessions() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");

		String password = service.resetPassword("admin");

		me(session).andExpect(status().isUnauthorized());
		login("admin", PASSWORD).andExpect(status().isUnauthorized());
		login("admin", password).andExpect(jsonPath("$.mustChangePassword").value(true));
	}

	@Test
	void resetsOnlyActiveAdmins() {
		createEmployee("ana.lima", "Ana");
		createAdmin("inactive");
		jdbc.update("update account set active = false where username = 'inactive'");

		for (String username : new String[] { "ana.lima", "inactive", "nobody" }) {
			assertThatIllegalArgumentException().isThrownBy(() -> service.resetPassword(username));
		}
	}

}
