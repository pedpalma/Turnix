package noc.schedule.changelog;

public enum ChangeField {

	USERNAME, NAME,

	/** Dia de folga fixa da pessoa, como MONDAY. */
	FIXED_DAY_OFF,

	/** Se a folga fixa está ligada: true ou false. */
	FIXED_DAYS_OFF,

	/** Ids dos funcionários separados por vírgula, a começar por quem fica na próxima semana. */
	ROTATION,

	MONTH, HOLIDAY,

	/** Entrada de uma pessoa em um dia da escala, com a situação inicial. */
	JOINED,

	/** Saída de uma pessoa de um dia da escala, com a situação que ela tinha. */
	LEFT,

	STATUS,

	/** Id do funcionário de plantão. */
	ON_CALL,

	NOTE,

	/** Quando o backup foi gerado. */
	BACKUP

}
