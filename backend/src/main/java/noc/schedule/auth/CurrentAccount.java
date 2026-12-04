package noc.schedule.auth;

import noc.schedule.account.Account;
import noc.schedule.account.Employee;
import noc.schedule.account.Role;

/**
 * Conta que faz o pedido atual.
 *
 * @param employeeId pessoa da escala; nulo para admin
 * @param name nome na escala; nulo para admin, que não aparece nela
 */
public record CurrentAccount(Long accountId, Long sessionId, Long employeeId, String username, String name,
		Role role, boolean mustChangePassword) {

	static CurrentAccount of(Session session) {
		Account account = session.getAccount();
		Employee employee = account.getEmployee();
		return new CurrentAccount(account.getId(), session.getId(), employee == null ? null : employee.getId(),
				account.getUsername(), employee == null ? null : employee.getName(), account.getRole(),
				account.isMustChangePassword());
	}

}
