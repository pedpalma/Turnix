package noc.schedule.auth;

import noc.schedule.account.Account;
import noc.schedule.account.AccountRepository;
import noc.schedule.account.PasswordPolicy;
import noc.schedule.web.ApiException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class PasswordChanger {

	private final AccountRepository accounts;

	private final SessionRepository sessions;

	private final PasswordEncoder passwordEncoder;

	PasswordChanger(AccountRepository accounts, SessionRepository sessions, PasswordEncoder passwordEncoder) {
		this.accounts = accounts;
		this.sessions = sessions;
		this.passwordEncoder = passwordEncoder;
	}

	/** Troca a senha e encerra as outras sessões. No primeiro acesso, a senha atual não é pedida. */
	@Transactional
	public void change(CurrentAccount current, String currentPassword, String newPassword) {
		// A sessão é conferida depois de travar a conta: uma senha nova criada pelo admin pode tê-la encerrado.
		Account account = accounts.findByIdForUpdate(current.accountId())
			.filter(found -> sessions.existsById(current.sessionId()))
			.orElseThrow(UnauthenticatedException::new);
		if (!account.isMustChangePassword() && (currentPassword == null
				|| !passwordEncoder.matches(currentPassword, account.getPasswordHash()))) {
			throw new WrongCurrentPasswordException();
		}
		if (!PasswordPolicy.fitsBcrypt(newPassword)) {
			throw ApiException.invalidField("newPassword", "A senha é longa demais.");
		}
		if (passwordEncoder.matches(newPassword, account.getPasswordHash())) {
			throw ApiException.invalidField("newPassword", "Escolha uma senha diferente da atual.");
		}
		account.changePassword(passwordEncoder.encode(newPassword));
		sessions.deleteOthers(account.getId(), current.sessionId());
	}

}
