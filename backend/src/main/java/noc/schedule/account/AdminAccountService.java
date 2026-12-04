package noc.schedule.account;

import java.util.List;
import noc.schedule.auth.SessionRepository;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeField;
import noc.schedule.changelog.ChangeLog;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operações feitas no servidor, por quem tem acesso a ele. Devolvem a senha provisória. */
@Service
public class AdminAccountService {

	private final AccountRepository accounts;

	private final SessionRepository sessions;

	private final ChangeLog changeLog;

	private final PasswordEncoder passwordEncoder;

	AdminAccountService(AccountRepository accounts, SessionRepository sessions, ChangeLog changeLog,
			PasswordEncoder passwordEncoder) {
		this.accounts = accounts;
		this.sessions = sessions;
		this.changeLog = changeLog;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional
	public String create(String rawUsername) {
		accounts.lockChanges();
		String username = Usernames.normalize(rawUsername);
		if (!Usernames.isValid(username)) {
			throw new IllegalArgumentException("Usuário inválido. " + Usernames.INVALID_MESSAGE);
		}
		if (accounts.existsByUsername(username)) {
			throw new IllegalArgumentException("Já existe uma conta com o usuário " + username + ".");
		}
		String password = ProvisionalPasswords.generate();
		Account account = accounts.save(Account.admin(username, passwordEncoder.encode(password)));
		changeLog.recordAccount(null, ChangeAction.ACCOUNT_CREATED, account.getId(),
				List.of(Change.of(ChangeField.USERNAME, null, username)));
		return password;
	}

	@Transactional
	public String resetPassword(String rawUsername) {
		accounts.lockChanges();
		String username = Usernames.normalize(rawUsername);
		Account account = accounts.findByUsername(username)
			.flatMap(found -> accounts.findByIdForUpdate(found.getId()))
			.filter(found -> found.getRole() == Role.ADMIN && found.isActive())
			.orElseThrow(
					() -> new IllegalArgumentException("Não há um admin ativo com o usuário " + username + "."));
		String password = ProvisionalPasswords.generate();
		account.resetPassword(passwordEncoder.encode(password));
		sessions.deleteByAccountId(account.getId());
		changeLog.recordAccount(null, ChangeAction.PASSWORD_RESET, account.getId(), List.of());
		return password;
	}

}
