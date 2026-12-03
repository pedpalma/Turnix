package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import noc.schedule.account.Account;
import noc.schedule.account.AdminAccountService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PasswordChangeTests extends AuthTestSupport {

	private static final String NEW_PASSWORD = "brand-new-password";

	@Autowired
	private SessionService sessionService;

	@Autowired
	private PasswordChanger passwordChanger;

	@Autowired
	private AdminAccountService adminAccounts;

	@Test
	void changesThePasswordAndEndsTheOtherSessions() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");
		Cookie other = sessionOf("admin");

		changePassword(session, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

		me(session).andExpect(status().isOk());
		me(other).andExpect(status().isUnauthorized());
		login("admin", PASSWORD).andExpect(status().isUnauthorized());
		login("admin", NEW_PASSWORD).andExpect(status().isOk());
	}

	@Test
	void requiresTheCurrentPassword() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");

		changePassword(session, null, NEW_PASSWORD).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.currentPassword").value("A senha atual está incorreta."));
		changePassword(session, "wrong-password", NEW_PASSWORD).andExpect(status().isBadRequest());
		login("admin", PASSWORD).andExpect(status().isOk());
	}

	@Test
	void limitsGuessesOfTheCurrentPassword() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");
		for (int i = 0; i < 5; i++) {
			changePassword(session, "wrong-password", NEW_PASSWORD).andExpect(status().isBadRequest());
		}

		changePassword(session, PASSWORD, NEW_PASSWORD).andExpect(status().isTooManyRequests());
	}

	@Test
	void firstAccessDoesNotAskForTheProvisionalPassword() throws Exception {
		createFirstAccessEmployee("ana.lima", "Ana");
		Cookie session = sessionOf("ana.lima");
		me(session).andExpect(jsonPath("$.mustChangePassword").value(true));

		changePassword(session, null, NEW_PASSWORD).andExpect(status().isNoContent());

		me(session).andExpect(jsonPath("$.mustChangePassword").value(false));
	}

	@Test
	void theNewPasswordCannotBeTheProvisionalOne() throws Exception {
		createFirstAccessEmployee("ana.lima", "Ana");

		changePassword(sessionOf("ana.lima"), null, PASSWORD).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.newPassword").value("Escolha uma senha diferente da atual."));
	}

	/** O pedido já tinha passado pela autenticação quando o admin recriou a senha. */
	@Test
	void aSessionEndedByAPasswordResetCannotChooseTheNewPassword() {
		Account account = createAdmin("admin");
		CurrentAccount current = sessionService.open(account.getId(), account.getPasswordHash()).orElseThrow().account();
		String provisional = adminAccounts.resetPassword("admin");

		assertThatExceptionOfType(UnauthenticatedException.class)
			.isThrownBy(() -> passwordChanger.change(current, null, NEW_PASSWORD));

		String hash = accounts.findByUsername("admin").orElseThrow().getPasswordHash();
		assertThat(passwordEncoder.matches(provisional, hash)).isTrue();
	}

	@Test
	void enforcesTheLengthLimits() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");

		changePassword(session, PASSWORD, " ".repeat(8)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.newPassword").value("Informe a nova senha."));
		changePassword(session, PASSWORD, "1234567").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.newPassword").value("Use pelo menos 8 caracteres."));
		// 40 caracteres, mas 80 bytes em UTF-8.
		changePassword(session, PASSWORD, "é".repeat(40)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.newPassword").value("A senha é longa demais."));
		changePassword(session, PASSWORD, "a".repeat(72)).andExpect(status().isNoContent());
	}

}
