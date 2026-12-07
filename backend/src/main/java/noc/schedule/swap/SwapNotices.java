package noc.schedule.swap;

import static noc.schedule.notification.Notifier.day;

import java.util.Collection;
import noc.schedule.auth.CurrentAccount;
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
		notifier.toAdmins(null, NotificationType.SWAP_AWAITING_APPROVAL,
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

	/** Se a troca já esperava a gerência, os admins também são avisados. */
	void cancelled(SwapRow swap) {
		toColleague(swap, NotificationType.SWAP_CANCELLED,
				swap.requesterName() + " cancelou a troca dos dias " + days(swap) + ".");
		if (swap.status() == SwapStatus.PENDING_ADMIN) {
			notifier.toAdmins(null, NotificationType.SWAP_CANCELLED, swap.requesterName() + " cancelou a troca com "
					+ swap.colleagueName() + ", dos dias " + days(swap) + ", que esperava sua aprovação.",
					Notifier.SWAPS_LINK);
		}
	}

	/**
	 * Para as duas pessoas de cada troca que deixou de valer porque a escala mudou e, se ela já esperava a gerência,
	 * para os admins.
	 *
	 * @param actor quem tentou dar o passo e já viu o erro, que não é avisado; nulo para avisar todos
	 */
	void invalidated(Collection<Long> ids, CurrentAccount actor) {
		Long employeeToSkip = actor == null ? null : actor.employeeId();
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
			// Só uma troca aceita pelo colega tem resposta dele; as abertas sem ela ainda não chegaram à gerência.
			if (swap.answeredAt() != null) {
				notifier.toAdmins(actor == null ? null : actor.accountId(), NotificationType.SWAP_INVALIDATED,
						"A troca entre " + swap.requesterName() + " e " + swap.colleagueName() + reason,
						Notifier.SWAPS_LINK);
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
