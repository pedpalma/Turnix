package noc.schedule.auth;

import noc.schedule.account.AccountRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Faz as mudanças da gerência acontecerem uma por vez. */
@Component
public class ChangeLock {

	private final AccountRepository accounts;

	private final SessionRepository sessions;

	ChangeLock(AccountRepository accounts, SessionRepository sessions) {
		this.accounts = accounts;
		this.sessions = sessions;
	}

	/**
	 * Vale até o fim da transação e deve vir antes de qualquer leitura. Confere a sessão depois de esperar a vez:
	 * a mudança anterior pode ter tirado o acesso de quem pediu esta.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void acquire(CurrentAccount current) {
		accounts.lockChanges();
		if (!sessions.existsById(current.sessionId())) {
			throw new UnauthenticatedException();
		}
	}

}
