package noc.schedule.account;

import noc.schedule.auth.SessionRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operações feitas no servidor, por quem tem acesso a ele. Devolvem a senha provisória. */
@Service
public class AdminAccountService {

	private final AccountRepository accounts;

	private final SessionRepository sessions;

	private final PasswordEncoder passwordEncoder;

	AdminAccountService(AccountRepository accounts, SessionRepository sessions, PasswordEncoder passwordEncoder) {
		this.accounts = accounts;
		this.sessions = sessions;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public String create(String rawUsername) {
		accounts.lockAccountChanges();
		String username = Usernames.normalize(rawUsername);
		if (!Usernames.isValid(username)) {
			throw new IllegalArgumentException("Usuário inválido. " + Usernames.INVALID_MESSAGE);
		}
		if (accounts.existsByUsername(username)) {
			throw new IllegalArgumentException("Já existe uma conta com o usuário " + username + ".");
		}
		String password = ProvisionalPasswords.generate();
		accounts.save(Account.admin(username, passwordEncoder.encode(password)));
		return password;
	}

	@Transactional
	public String resetPassword(String rawUsername) {
		accounts.lockAccountChanges();
		String username = Usernames.normalize(rawUsername);
		Account account = accounts.findByUsername(username)
			.flatMap(found -> accounts.findByIdForUpdate(found.getId()))
			.filter(found -> found.getRole() == Role.ADMIN && found.isActive())
			.orElseThrow(
					() -> new IllegalArgumentException("Não há um admin ativo com o usuário " + username + "."));
		String password = ProvisionalPasswords.generate();
		account.resetPassword(passwordEncoder.encode(password));
		sessions.deleteByAccountId(account.getId());
		return password;
	}

}
