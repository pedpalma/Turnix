package noc.schedule.changelog;

public enum ChangeAction {

	ACCOUNT_CREATED, ACCOUNT_UPDATED, ACCOUNT_DEACTIVATED, ACCOUNT_REACTIVATED, PASSWORD_RESET,

	/** Efeito da criação ou da reativação de uma conta na escala publicada. */
	EMPLOYEE_JOINED,

	/** Efeito da desativação de uma conta na escala publicada. */
	EMPLOYEE_LEFT,

	ROTATION_CHANGED,

	/** Efeito da mudança de ordem do plantão na escala publicada. */
	ON_CALL_CHANGED,

	HOLIDAY_ADDED, HOLIDAY_REMOVED, MONTH_CREATED, MONTH_PUBLISHED,

	DAY_CHANGED, VACATION_ADDED, ABSENCE_ADDED,

	/** Volta de uma pessoa ao padrão entre duas datas. */
	STANDARD_RESTORED,

	/** Distribuição do trabalho em vários fins de semana e feriados de uma vez. */
	SPECIAL_DAYS_CHANGED,

	/** Troca aprovada: duas pessoas trocam a situação em dois dias. */
	SWAP_APPROVED,

	/** Folga fixa ligada ou desligada, com o efeito nos rascunhos. */
	FIXED_DAYS_OFF_CHANGED,

	BACKUP_CREATED, BACKUP_RESTORED;

	/**
	 * Se quem teve a situação ou o plantão mudados em um mês publicado recebe um aviso. A troca aprovada tem aviso
	 * próprio. Na desativação, quem sai já não recebe avisos, mas o plantão dele passa a outras pessoas.
	 */
	boolean notifiesPeople() {
		return switch (this) {
			case ACCOUNT_DEACTIVATED, ROTATION_CHANGED, HOLIDAY_ADDED, HOLIDAY_REMOVED, DAY_CHANGED, VACATION_ADDED, ABSENCE_ADDED,
					STANDARD_RESTORED, SPECIAL_DAYS_CHANGED ->
				true;
			default -> false;
		};
	}

	/** Como a ação aparece para a equipe, que não vê contas nem a ordem do plantão. */
	ChangeAction forTeam() {
		return switch (this) {
			case ACCOUNT_CREATED, ACCOUNT_REACTIVATED -> EMPLOYEE_JOINED;
			case ACCOUNT_DEACTIVATED -> EMPLOYEE_LEFT;
			case ROTATION_CHANGED -> ON_CALL_CHANGED;
			default -> this;
		};
	}

}
