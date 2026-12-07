package noc.schedule.swap;

import static noc.schedule.notification.Notifier.day;

import java.util.Collection;
import noc.schedule.notification.NotificationType;
import noc.schedule.notification.Notifier;
import noc.schedule.swap.SwapService.SwapRow;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Avisa os envolvidos em cada passo de uma troca. Quem deu o passo não é avisado. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class SwapNotices {

	private final Notifier notifier;

	private final JdbcClient jdbc;

	SwapNotices(Notifier notifier, JdbcClient jdbc) {
		this.notifier = notifier;
		this.jdbc = jdbc;
	}

	void requested(SwapRow swap) {
		toColleague(swap, NotificationType.SWAP_REQUESTED, swap.requesterName() + " pede para você trabalhar no dia "
				+ day(swap.requesterDate()) + " e folgar no dia " + day(swap.colleagueDate()) + ".");
	}

	void accepted(SwapRow swap) {
		toRequester(swap, NotificationType.SWAP_ACCEPTED,
				swap.colleagueName() + " aceitou a troca: você folga no dia " + day(swap.requesterDate())
						+ " e trabalha no dia " + day(swap.colleagueDate()) + ", se a gerência aprovar.");
		notifier.toAdmins(NotificationType.SWAP_AWAITING_APPROVAL,
				swap.requesterName() + " e " + swap.colleagueName() + " combinaram uma troca dos dias "
						+ days(swap) + ", que espera sua aprovação.",
				Notifier.SWAPS_LINK);
	}

	void rejectedByColleague(SwapRow swap) {
		toRequester(swap, NotificationType.SWAP_REJECTED,
				swap.colleagueName() + " recusou a troca dos dias " + days(swap) + ".");
	}

	void rejectedByAdmin(SwapRow swap) {
		toRequester(swap, NotificationType.SWAP_REJECTED,
				"A gerência recusou a troca com " + swap.colleagueName() + ", dos dias " + days(swap) + ".");
		toColleague(swap, NotificationType.SWAP_REJECTED,
				"A gerência recusou a troca com " + swap.requesterName() + ", dos dias " + days(swap) + ".");
	}

	void approved(SwapRow swap) {
		toRequester(swap, NotificationType.SWAP_APPROVED,
				"A gerência aprovou a troca com " + swap.colleagueName() + ": você folga no dia "
						+ day(swap.requesterDate()) + " e trabalha no dia " + day(swap.colleagueDate()) + ".");
		toColleague(swap, NotificationType.SWAP_APPROVED,
				"A gerência aprovou a troca com " + swap.requesterName() + ": você folga no dia "
						+ day(swap.colleagueDate()) + " e trabalha no dia " + day(swap.requesterDate()) + ".");
	}

	void cancelled(SwapRow swap) {
		toColleague(swap, NotificationType.SWAP_CANCELLED,
				swap.requesterName() + " cancelou a troca dos dias " + days(swap) + ".");
	}

	/**
	 * Para as duas pessoas de cada troca que deixou de valer porque a escala mudou.
	 *
	 * @param employeeToSkip quem tentou dar o passo e já viu o erro; nulo para avisar as duas
	 */
	void invalidated(Collection<Long> ids, Long employeeToSkip) {
		if (ids.isEmpty()) {
			return;
		}
		for (SwapRow swap : jdbc.sql(SwapService.SELECT + "where s.id in (:ids) order by s.id")
			.param("ids", ids)
			.query(SwapService.ROW)
			.list()) {
			String reason = ", dos dias " + days(swap) + ", deixou de valer porque a escala mudou.";
			if (!swap.requesterId().equals(employeeToSkip)) {
				toRequester(swap, NotificationType.SWAP_INVALIDATED, "A troca com " + swap.colleagueName() + reason);
			}
			if (!swap.colleagueId().equals(employeeToSkip)) {
				toColleague(swap, NotificationType.SWAP_INVALIDATED, "A troca com " + swap.requesterName() + reason);
			}
		}
	}

	private void toRequester(SwapRow swap, NotificationType type, String text) {
		notifier.toEmployee(swap.requesterId(), type, text, Notifier.SWAPS_LINK);
	}

	private void toColleague(SwapRow swap, NotificationType type, String text) {
		notifier.toEmployee(swap.colleagueId(), type, text, Notifier.SWAPS_LINK);
	}

	private static String days(SwapRow swap) {
		return day(swap.requesterDate()) + " e " + day(swap.colleagueDate());
	}

}
