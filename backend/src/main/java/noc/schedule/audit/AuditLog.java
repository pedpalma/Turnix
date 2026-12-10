package noc.schedule.audit;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.Optional;
import noc.schedule.auth.CurrentAccount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Grava a auditoria, com o IP e o navegador do pedido atual. Cada registro é gravado na própria transação, para ficar
 * mesmo quando a ação dá erro. Uma falha ao gravar vai para o log e não desfaz a ação, que muitas vezes já terminou.
 * Os registros com mais de um ano são apagados a cada gravação.
 */
@Component
public class AuditLog {

	static final Period KEPT_FOR = Period.ofYears(1);

	private static final Logger log = LoggerFactory.getLogger(AuditLog.class);

	private static final int MAX_DETAIL = 200;

	private static final int MAX_USERNAME = 60;

	private static final int MAX_IP = 45;

	private static final int MAX_USER_AGENT = 300;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final TransactionTemplate ownTransaction;

	AuditLog(JdbcClient jdbc, Clock clock, PlatformTransactionManager transactions) {
		this.jdbc = jdbc;
		this.clock = clock;
		this.ownTransaction = new TransactionTemplate(transactions);
		this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/** Uma ação da conta que fez o pedido. */
	public void record(AuditType type, CurrentAccount current, String detail) {
		record(type, current.accountId(), current.username(), detail);
	}

	/**
	 * @param accountId nulo quando não há conta, como no login com um usuário que não existe
	 * @param username o usuário da conta ou o digitado
	 */
	public void record(AuditType type, Long accountId, String username, String detail) {
		try {
			ownTransaction.executeWithoutResult(status -> insert(type, accountId, username, detail));
		}
		catch (RuntimeException ex) {
			log.error("Audit record failed: {}", type, ex);
		}
	}

	/**
	 * Depois de restaurar um backup do próprio sistema, as contas que já existiam voltam com o mesmo id, e as criadas
	 * depois somem. Os registros delas ficam sem conta, para não passarem a uma conta nova que receba o mesmo id; o
	 * usuário continua no registro.
	 */
	public void forgetMissingAccounts() {
		jdbc.sql("update audit_event set account_id = null where account_id is not null "
				+ "and account_id not in (select id from account)")
			.update();
	}

	private void insert(AuditType type, Long accountId, String username, String detail) {
		OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);
		Optional<HttpServletRequest> request = Optional.ofNullable(RequestContextHolder.getRequestAttributes())
			.filter(ServletRequestAttributes.class::isInstance)
			.map(attributes -> ((ServletRequestAttributes) attributes).getRequest());
		jdbc.sql("delete from audit_event where created_at < :limit").param("limit", now.minus(KEPT_FOR)).update();
		jdbc.sql("insert into audit_event (type, account_id, username, detail, ip, user_agent, created_at) "
				+ "values (:type, :account, :username, :detail, :ip, :userAgent, :now)")
			.param("type", type.name())
			.param("account", accountId)
			.param("username", clean(username, MAX_USERNAME))
			.param("detail", clean(detail, MAX_DETAIL))
			.param("ip", clean(request.map(HttpServletRequest::getRemoteAddr).orElse(null), MAX_IP))
			.param("userAgent", clean(request.map(AuditLog::userAgent).orElse(null), MAX_USER_AGENT))
			.param("now", now)
			.update();
	}

	/** O firewall do Spring Security recusa a leitura de um cabeçalho com caracteres de controle. */
	private static String userAgent(HttpServletRequest request) {
		try {
			return request.getHeader(HttpHeaders.USER_AGENT);
		}
		catch (RequestRejectedException ex) {
			return null;
		}
	}

	/** Sem caracteres de controle, que o banco pode recusar, e no tamanho da coluna. */
	static String clean(String value, int max) {
		if (value == null) {
			return null;
		}
		String printable = value.replaceAll("\\p{Cntrl}", "");
		return printable.length() <= max ? printable : printable.substring(0, max);
	}

}
