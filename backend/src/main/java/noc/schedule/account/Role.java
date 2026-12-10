package noc.schedule.account;

public enum Role {

	/** Gerencia a escala, as contas e o backup. Não aparece na escala. */
	ADMIN,

	/** Aparece na escala, pede e responde trocas. */
	EMPLOYEE,

	/** Recursos humanos: vê tudo o que o admin vê, sem mudar nada. Não aparece na escala. */
	HR;

	/** Se vê toda a escala, inclusive os rascunhos, as contas e o histórico completo. */
	public boolean seesEverything() {
		return this == ADMIN || this == HR;
	}

}
