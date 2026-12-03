package noc.schedule.auth;

import java.util.Optional;
import noc.schedule.account.Account;
import noc.schedule.account.AccountRepository;
import noc.schedule.account.Usernames;
import noc.schedule.auth.AttemptLimiter.Attempt;
import noc.schedule.auth.AttemptLimiter.Limit;
import noc.schedule.auth.SessionService.OpenedSession;
import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class AuthService {

	static final int MAX_FAILURES_PER_USER = 5;

	/** Maior que o limite por usuário, porque a equipe pode sair pelo mesmo IP. */
	static final int MAX_FAILURES_PER_IP = 30;

	private final AccountRepository accounts;

	private final SessionService sessionService;

	private final PasswordChanger passwordChanger;

	private final PasswordEncoder passwordEncoder;

	private final AttemptLimiter limiter;

	/** Conferido quando a conta não existe, para a resposta levar o mesmo tempo. */
	private final String unusableHash;

	AuthService(AccountRepository accounts, SessionService sessionService, PasswordChanger passwordChanger,
			PasswordEncoder passwordEncoder, AttemptLimiter limiter) {
		this.accounts = accounts;
		this.sessionService = sessionService;
		this.passwordChanger = passwordChanger;
		this.passwordEncoder = passwordEncoder;
		this.limiter = limiter;
		this.unusableHash = passwordEncoder.encode("unusable");
	}

	OpenedSession login(String rawUsername, String password, String ip) {
		String username = Usernames.normalize(rawUsername);
		String userKey = "login:" + ip + ":" + username;
		Attempt attempt = limiter.begin(new Limit(userKey, MAX_FAILURES_PER_USER),
				new Limit("login:" + ip, MAX_FAILURES_PER_IP));
		Optional<OpenedSession> session;
		try {
			session = verify(username, password)
				.flatMap(account -> sessionService.open(account.getId(), account.getPasswordHash()));
		}
		catch (RuntimeException ex) {
			attempt.undo();
			throw ex;
		}
		if (session.isEmpty()) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Usuário ou senha incorretos.");
		}
		attempt.succeed(userKey);
		return session.get();
	}

	private Optional<Account> verify(String username, String password) {
		Optional<Account> account = Optional.of(username)
			.filter(Usernames::isValid)
			.flatMap(accounts::findByUsername)
			.filter(Account::isActive);
		String hash = account.map(Account::getPasswordHash).orElse(unusableHash);
		boolean matches = passwordEncoder.matches(password, hash);
		return account.filter(found -> matches);
	}

	void changePassword(CurrentAccount current, String currentPassword, String newPassword) {
		String key = "password:" + current.accountId();
		Attempt attempt = limiter.begin(new Limit(key, MAX_FAILURES_PER_USER));
		try {
			passwordChanger.change(current, currentPassword, newPassword);
		}
		catch (WrongCurrentPasswordException ex) {
			throw ApiException.invalidField("currentPassword", "A senha atual está incorreta.");
		}
		catch (RuntimeException ex) {
			attempt.undo();
			throw ex;
		}
		attempt.succeed(key);
	}

}
