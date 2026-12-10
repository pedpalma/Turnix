package noc.schedule.account;

import java.time.DayOfWeek;

/**
 * @param name nome na escala; nulo para admin, que não aparece nela
 * @param fixedDayOff dia útil de folga fixa, mesmo com a folga fixa desligada; nulo se não há
 */
record AccountResponse(Long id, String username, String name, DayOfWeek fixedDayOff, Role role, boolean active,
		boolean mustChangePassword) {

	static AccountResponse of(Account account) {
		Employee employee = account.getEmployee();
		return new AccountResponse(account.getId(), account.getUsername(),
				employee == null ? null : employee.getName(), employee == null ? null : employee.getFixedDayOff(),
				account.getRole(), account.isActive(), account.isMustChangePassword());
	}

}
