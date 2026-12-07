package noc.schedule.notification;

public enum NotificationType {

	/** A gerência mudou dias da pessoa em um mês publicado. */
	SCHEDULE_CHANGED,

	MONTH_PUBLISHED,

	/** Um colega pediu uma troca com a pessoa. */
	SWAP_REQUESTED,

	/** O colega aceitou a troca que a pessoa pediu. */
	SWAP_ACCEPTED,

	/** Para a gerência: uma troca aceita pelos dois espera a aprovação. */
	SWAP_AWAITING_APPROVAL,

	SWAP_REJECTED, SWAP_APPROVED, SWAP_CANCELLED, SWAP_INVALIDATED

}
