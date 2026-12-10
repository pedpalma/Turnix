package noc.schedule.auth;

import noc.schedule.account.Account;
import noc.schedule.account.AccountRepository;
import noc.schedule.audit.AuditLog;
import noc.schedule.audit.AuditType;
import noc.schedule.auth.AttemptLimiter.Attempt;
import noc.schedule.auth.AttemptLimiter.Limit;
import noc.schedule.web.ApiException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Pede a senha de novo antes de uma ação grave, com o mesmo limite de erros da troca de senha. */
@Component
public class PasswordConfirmation {

	private final AccountRepository accounts;

	private final PasswordEncoder passwordEncoder;

	private final AttemptLimiter limiter;

	private final AuditLog audit;

	PasswordConfirmation(AccountRepository accounts, PasswordEncoder passwordEncoder, AttemptLimiter limiter,
			AuditLog audit) {
		this.accounts = accounts;
		this.passwordEncoder = passwordEncoder;
		this.limiter = limiter;
		this.audit = audit;
	}

	/** @param field campo do formulário que recebe a mensagem de erro */
	public void confirm(CurrentAccount current, String password, String field) {
		if (password == null || password.isEmpty()) {
			throw ApiException.invalidField(field, "Informe a sua senha.");
		}
		String key = "password:" + current.accountId();
		Attempt attempt = limiter.begin(new Limit(key, AuthService.MAX_FAILURES_PER_USER));
		boolean matches;
		try {
			matches = accounts.findById(current.accountId())
				.map(Account::getPasswordHash)
				.filter(hash -> passwordEncoder.matches(password, hash))
				.isPresent();
		}
		catch (RuntimeException ex) {
			attempt.undo();
			throw ex;
		}
		if (!matches) {
			if (attempt.blocks()) {
				audit.record(AuditType.PASSWORD_BLOCKED, current, null);
			}
			throw ApiException.invalidField(field, "A senha está incorreta.");
		}
		attempt.succeed(key);
	}

}
