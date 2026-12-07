package noc.schedule.notification;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.web.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** O sininho: os avisos mais recentes de cada conta. */
@Service
class NotificationService {

	static final int LIMIT = 30;

	private final JdbcClient jdbc;

	private final Clock clock;

	NotificationService(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Os mais recentes primeiro, sem os que passaram do prazo, mesmo que ainda não tenham sido apagados. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public NotificationsResponse list(CurrentAccount current) {
		OffsetDateTime since = clock.instant().atOffset(ZoneOffset.UTC).minus(Notifier.KEPT_FOR);
		List<NotificationResponse> notifications = jdbc
			.sql("select id, type, text, link, read_at is not null as read, created_at from notification "
					+ "where account_id = :account and created_at >= :since order by id desc limit :limit")
			.param("account", current.accountId())
			.param("since", since)
			.param("limit", LIMIT)
			.query((row, number) -> new NotificationResponse(row.getLong("id"),
					NotificationType.valueOf(row.getString("type")), row.getString("text"), row.getString("link"),
					row.getBoolean("read"), row.getObject("created_at", OffsetDateTime.class).toInstant()))
			.list();
		long unread = jdbc
			.sql("select count(*) from notification where account_id = :account and created_at >= :since "
					+ "and read_at is null")
			.param("account", current.accountId())
			.param("since", since)
			.query(Long.class)
			.single();
		return new NotificationsResponse(notifications, unread);
	}

	/**
	 * Marca como lidos os avisos até o informado. Os que chegaram depois de a lista ser vista continuam por ler.
	 */
	@Transactional
	public void markRead(CurrentAccount current, ReadRequest request) {
		if (request == null || request.upTo() == null) {
			throw ApiException.invalidField("upTo", "Informe o último aviso visto.");
		}
		jdbc.sql("update notification set read_at = :now where account_id = :account and read_at is null "
				+ "and id <= :upTo")
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.param("account", current.accountId())
			.param("upTo", request.upTo())
			.update();
	}

	/** @param unread quantos ainda não foram lidos, inclusive os que não couberam na lista */
	record NotificationsResponse(List<NotificationResponse> notifications, long unread) {
	}

	/** @param link página do site que mostra o assunto */
	record NotificationResponse(Long id, NotificationType type, String text, String link, boolean read,
			Instant createdAt) {
	}

	/** @param upTo id do aviso mais recente que a pessoa viu */
	record ReadRequest(Long upTo) {
	}

}
