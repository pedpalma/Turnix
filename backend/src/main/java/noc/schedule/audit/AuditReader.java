package noc.schedule.audit;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import noc.schedule.web.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Consulta da auditoria, para admin e RH. */
@Service
class AuditReader {

	static final int PAGE_SIZE = 50;

	private final JdbcClient jdbc;

	private final Clock clock;

	AuditReader(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/**
	 * @param accountId só os registros desta conta; nulo para todos
	 * @param type só deste tipo; nulo para todos
	 * @param from primeiro dia, no fuso de São Paulo; nulo para desde o começo
	 * @param to último dia, incluído; nulo para até hoje
	 * @param page a começar por 1, com o mais recente
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public AuditResponse find(Long accountId, AuditType type, LocalDate from, LocalDate to, int page) {
		if (page < 1) {
			throw ApiException.invalidField("page", "As páginas começam em 1.");
		}
		if (from != null && to != null && to.isBefore(from)) {
			throw ApiException.invalidField("to", "O fim do período precisa ser depois do começo.");
		}
		List<Entry> rows = jdbc
			.sql("select v.id, v.type, v.account_id, coalesce(e.name, a.username) as account_name, v.username, "
					+ "v.detail, v.ip, v.user_agent, v.created_at from audit_event v "
					+ "left join account a on a.id = v.account_id left join employee e on e.id = a.employee_id "
					+ "where (cast(:account as bigint) is null or v.account_id = :account) "
					+ "and (cast(:type as varchar) is null or v.type = :type) "
					+ "and (cast(:from as timestamptz) is null or v.created_at >= :from) "
					+ "and (cast(:to as timestamptz) is null or v.created_at < :to) "
					+ "order by v.id desc limit :limit offset :offset")
			.param("account", accountId)
			.param("type", type == null ? null : type.name())
			.param("from", startOf(from))
			.param("to", startOf(to == null ? null : to.plusDays(1)))
			.param("limit", PAGE_SIZE + 1)
			.param("offset", (page - 1L) * PAGE_SIZE)
			.query((row, number) -> {
				Long account = row.getObject("account_id", Long.class);
				return new Entry(row.getLong("id"), row.getObject("created_at", OffsetDateTime.class).toInstant(),
						AuditType.valueOf(row.getString("type")),
						account == null || row.getString("account_name") == null ? null
								: new Person(account, row.getString("account_name")),
						row.getString("username"), row.getString("detail"), row.getString("ip"),
						row.getString("user_agent"));
			})
			.list();
		return new AuditResponse(rows.stream().limit(PAGE_SIZE).toList(), rows.size() > PAGE_SIZE);
	}

	private OffsetDateTime startOf(LocalDate date) {
		return date == null ? null : date.atStartOfDay(clock.getZone()).toOffsetDateTime();
	}

	record AuditResponse(List<Entry> entries, boolean hasMore) {
	}

	/**
	 * @param account a conta envolvida, com o nome de agora; nula se não houver
	 * @param username o usuário no momento, ou o digitado no login errado
	 */
	record Entry(Long id, Instant createdAt, AuditType type, Person account, String username, String detail,
			String ip, String userAgent) {
	}

	record Person(Long id, String name) {
	}

}
