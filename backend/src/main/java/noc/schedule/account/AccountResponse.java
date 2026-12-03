package noc.schedule.account;

/** @param name nome na escala; nulo para admin, que não aparece nela */
record AccountResponse(Long id, String username, String name, Role role, boolean active, boolean mustChangePassword) {

	static AccountResponse of(Account account) {
		String name = account.getEmployee() == null ? null : account.getEmployee().getName();
		return new AccountResponse(account.getId(), account.getUsername(), name, account.getRole(), account.isActive(),
				account.isMustChangePassword());
	}

}
