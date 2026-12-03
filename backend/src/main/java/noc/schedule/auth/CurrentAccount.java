package noc.schedule.auth;

import noc.schedule.account.Account;
import noc.schedule.account.Role;

/**
 * Conta que faz o pedido atual.
 *
 * @param name nome na escala; nulo para admin, que não aparece nela
 */
public record CurrentAccount(Long accountId, Long sessionId, String username, String name, Role role,
		boolean mustChangePassword) {

	static CurrentAccount of(Session session) {
		Account account = session.getAccount();
		String name = account.getEmployee() == null ? null : account.getEmployee().getName();
		return new CurrentAccount(account.getId(), session.getId(), account.getUsername(), name, account.getRole(),
				account.isMustChangePassword());
	}

}
