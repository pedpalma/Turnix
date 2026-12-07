package noc.schedule.swap;

enum SwapStatus {

	PENDING_COLLEAGUE, PENDING_ADMIN, APPROVED, REJECTED_BY_COLLEAGUE, REJECTED_BY_ADMIN, CANCELLED,

	/** A escala mudou em um dos dias, ou um deles chegou, antes da troca ser concluída. */
	INVALIDATED;

	boolean isOpen() {
		return this == PENDING_COLLEAGUE || this == PENDING_ADMIN;
	}

}
