package noc.schedule.changelog;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import noc.schedule.notification.Notifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Registro das mudanças, na mesma transação delas. Quem chama precisa ter a trava das mudanças. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class ChangeLog {

	private static final int BATCH_SIZE = 500;

	private final JdbcClient jdbc;

	private final JdbcTemplate batch;

	private final Notifier notifier;

	private final Clock clock;

	ChangeLog(JdbcClient jdbc, JdbcTemplate batch, Notifier notifier, Clock clock) {
		this.jdbc = jdbc;
		this.batch = batch;
		this.notifier = notifier;
		this.clock = clock;
	}

	/**
	 * Registra uma mudança da escala e avisa as pessoas que ela atinge em meses publicados. Sem nenhum valor
	 * diferente, nada é registrado.
	 */
	public void record(Long accountId, ChangeAction action, List<Change> changes) {
		record(accountId, action, null, changes);
	}

	/**
	 * Registra uma mudança de conta, mesmo que nenhum valor apareça nela, como a de senha.
	 *
	 * @param accountId quem fez; nulo para os comandos do servidor
	 * @param changes valores da conta e, se a escala também mudou, os dela
	 */
	public void recordAccount(Long accountId, ChangeAction action, Long targetAccountId, List<Change> changes) {
		record(accountId, action, Objects.requireNonNull(targetAccountId), changes);
	}

	/**
	 * A equipe só vê o que muda em meses já publicados. O resto fica em um registro à parte, e publicar um mês depois
	 * não revela o que foi feito no rascunho.
	 */
	private void record(Long accountId, ChangeAction action, Long targetAccountId, List<Change> changes) {
		Set<LocalDate> published = publishedMonths();
		Map<Boolean, List<Change>> byTeam = summarize(changes).stream()
			.collect(Collectors.partitioningBy(
					change -> change.date() != null && published.contains(change.date().withDayOfMonth(1))));
		if (targetAccountId != null || !byTeam.get(false).isEmpty()) {
			insert(accountId, action, Visibility.ADMIN, targetAccountId, byTeam.get(false));
		}
		if (!byTeam.get(true).isEmpty()) {
			insert(accountId, action.forTeam(), Visibility.TEAM, null, byTeam.get(true));
			if (action.notifiesPeople()) {
				notifier.scheduleChanged(byTeam.get(true));
			}
		}
	}

	private Set<LocalDate> publishedMonths() {
		return new HashSet<>(jdbc.sql("select first_day from schedule_month where status = 'PUBLISHED'")
			.query(LocalDate.class)
			.list());
	}

	/** Uma operação pode mudar o mesmo valor mais de uma vez: só contam o primeiro antes e o último depois. */
	private static List<Change> summarize(List<Change> changes) {
		record Key(Long employeeId, LocalDate date, ChangeField field) {
		}
		Collection<Change> merged = changes.stream()
			.collect(Collectors.toMap(change -> new Key(change.employeeId(), change.date(), change.field()),
					change -> change, (first, last) -> new Change(first.employeeId(), first.date(), first.field(),
							first.oldValue(), last.newValue()),
					LinkedHashMap::new))
			.values();
		return merged.stream().filter(change -> !Objects.equals(change.oldValue(), change.newValue())).toList();
	}

	private void insert(Long accountId, ChangeAction action, Visibility visibility, Long targetAccountId,
			List<Change> changes) {
		Long id = jdbc
			.sql("insert into change_log (account_id, action, visibility, target_account_id, created_at) "
					+ "values (cast(:account as bigint), :action, :visibility, cast(:target as bigint), :now) "
					+ "returning id")
			.param("account", accountId)
			.param("action", action.name())
			.param("visibility", visibility.name())
			.param("target", targetAccountId)
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.query(Long.class)
			.single();
		batch.batchUpdate("insert into change_log_item (change_log_id, employee_id, date, field, old_value, new_value) "
				+ "values (?, ?, ?, ?, ?, ?)", changes, BATCH_SIZE, (statement, change) -> {
					statement.setLong(1, id);
					statement.setObject(2, change.employeeId(), java.sql.Types.BIGINT);
					statement.setObject(3, change.date(), java.sql.Types.DATE);
					statement.setString(4, change.field().name());
					statement.setString(5, change.oldValue());
					statement.setString(6, change.newValue());
				});
	}

}
