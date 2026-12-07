package noc.schedule.swap;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import noc.schedule.changelog.Change;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Trocas em aberto, que deixam de valer quando a escala muda em um dos dias delas. */
@Component
public class OpenSwaps {

	static final String OPEN = "status in ('PENDING_COLLEAGUE', 'PENDING_ADMIN')";

	private final JdbcClient jdbc;

	private final SwapNotices notices;

	private final Clock clock;

	OpenSwaps(JdbcClient jdbc, SwapNotices notices, Clock clock) {
		this.jdbc = jdbc;
		this.notices = notices;
		this.clock = clock;
	}

	/**
	 * Encerra as trocas abertas que envolvem um dia de uma pessoa que mudou e avisa as duas pessoas de cada uma.
	 * Chamado a cada mudança da escala, na mesma transação.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void invalidate(Collection<Change> changes) {
		Set<PersonDay> changed = changes.stream()
			.filter(change -> change.employeeId() != null && change.date() != null)
			.map(change -> new PersonDay(change.employeeId(), change.date()))
			.collect(Collectors.toSet());
		if (changed.isEmpty()) {
			return;
		}
		// Uma troca com um dia que já chegou terminou por isso, não pela mudança: fica de fora dos avisos.
		expire(LocalDate.now(clock));
		List<Long> ids = jdbc.sql("select id, requester_id, colleague_id, requester_date, colleague_date "
				+ "from swap_request where " + OPEN)
			.query(OpenSwap.class)
			.list()
			.stream()
			.filter(swap -> swap.personDays().stream().anyMatch(changed::contains))
			.map(OpenSwap::id)
			.toList();
		if (!ids.isEmpty()) {
			jdbc.sql("update swap_request set status = 'INVALIDATED', decided_at = :now where id in (:ids)")
				.param("now", clock.instant().atOffset(ZoneOffset.UTC))
				.param("ids", ids)
				.update();
			notices.invalidated(ids, null);
		}
	}

	/** Encerra as trocas abertas com um dia que já chegou. */
	@Transactional(propagation = Propagation.MANDATORY)
	void expire(LocalDate today) {
		jdbc.sql("update swap_request set status = 'INVALIDATED', decided_at = :now where " + OPEN
				+ " and least(requester_date, colleague_date) <= :today")
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.param("today", today)
			.update();
	}

	/** Os dias de cada pessoa que estão em trocas abertas e ainda futuras. */
	Set<PersonDay> busy(LocalDate today) {
		return jdbc.sql("select id, requester_id, colleague_id, requester_date, colleague_date from swap_request "
				+ "where " + OPEN + " and least(requester_date, colleague_date) > :today")
			.param("today", today)
			.query(OpenSwap.class)
			.list()
			.stream()
			.flatMap(swap -> swap.personDays().stream())
			.collect(Collectors.toSet());
	}

	record PersonDay(Long employeeId, LocalDate date) {
	}

	record OpenSwap(Long id, Long requesterId, Long colleagueId, LocalDate requesterDate, LocalDate colleagueDate) {

		/** Cada pessoa muda nos dois dias da troca. */
		Set<PersonDay> personDays() {
			return Set.of(new PersonDay(requesterId, requesterDate), new PersonDay(requesterId, colleagueDate),
					new PersonDay(colleagueId, requesterDate), new PersonDay(colleagueId, colleagueDate));
		}

	}

}
