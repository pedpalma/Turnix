package noc.schedule.backup;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import noc.schedule.audit.AuditLog;
import noc.schedule.auth.ChangeLock;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.backup.BackupFile.Contents;
import noc.schedule.backup.BackupFile.Table;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeField;
import noc.schedule.changelog.ChangeLog;
import noc.schedule.web.ApiException;
import org.postgresql.PGConnection;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Backup e restauração de tudo que o sistema guarda, menos as sessões.
 * <p>
 * As duas operações têm a trava das mudanças. Com ela, as mudanças da gerência não acontecem no meio da cópia, e cada
 * tabela é lida de uma vez só.
 */
@Service
public class BackupService {

	/**
	 * Em uma ordem que respeita as chaves estrangeiras. Só ficam de fora session, notification, audit_event e
	 * flyway_schema_history: uma tabela nova precisa entrar aqui, ou o teste do backup falha. A auditoria não entra no
	 * arquivo nem é apagada na restauração.
	 */
	static final List<String> TABLES = List.of("employee", "account", "holiday", "on_call_turn", "schedule_month",
			"schedule_day", "assignment", "swap_request", "change_log", "change_log_item", "schedule_rules");

	static final int MAX_SIZE = 8 * 1024 * 1024;

	private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
		.withZone(ZoneId.of("America/Sao_Paulo"));

	private static final DateTimeFormatter COPY_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")
		.withZone(ZoneId.of("America/Sao_Paulo"));

	private final JdbcClient jdbc;

	private final DataSource dataSource;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	private final Clock clock;

	private final BackupProperties properties;

	private final AuditLog audit;

	BackupService(JdbcClient jdbc, DataSource dataSource, ChangeLock changeLock, ChangeLog changeLog, Clock clock,
			BackupProperties properties, AuditLog audit) {
		this.jdbc = jdbc;
		this.dataSource = dataSource;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
		this.clock = clock;
		this.properties = properties;
		this.audit = audit;
	}

	/** Se a conta existe, depois de uma restauração. */
	@Transactional(readOnly = true)
	boolean accountExists(Long id) {
		return jdbc.sql("select count(*) from account where id = :id").param("id", id).query(Long.class).single() > 0;
	}

	@Transactional
	public Backup create(CurrentAccount current) {
		changeLock.acquire(current);
		Instant now = clock.instant();
		changeLog.record(current.accountId(), ChangeAction.BACKUP_CREATED,
				List.of(Change.of(ChangeField.BACKUP, null, now.toString())));
		byte[] content = BackupFile.write(dump(now), properties.key());
		// Um backup maior que o limite não poderia ser restaurado.
		if (content.length > MAX_SIZE) {
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "BACKUP_TOO_LARGE",
					"Os dados passaram do limite de " + MAX_SIZE / 1024 / 1024
							+ " MB de um backup. Aumente o limite antes de baixar.");
		}
		return new Backup("escala-backup-" + FILE_DATE.format(now) + ".sql", content);
	}

	/** Confere o arquivo sem mudar nada. */
	@Transactional(readOnly = true)
	public Summary verify(byte[] file) {
		Contents contents = check(file);
		return new Summary(contents.createdAt(), contents.rows("account"), contents.rows("schedule_month"),
				contents.rows("change_log"));
	}

	/**
	 * Troca todos os dados pelos do backup, em uma única transação: qualquer erro desfaz tudo. Antes, guarda uma
	 * cópia do estado atual no servidor. Todas as sessões terminam, inclusive a de quem pediu, e os avisos são
	 * apagados.
	 */
	@Transactional
	public void restore(CurrentAccount current, byte[] file) {
		changeLock.acquire(current);
		Contents backup = check(file);
		Instant now = clock.instant();
		keepCopy(BackupFile.write(dump(now), properties.key()), now);

		List<String> cleared = new ArrayList<>(TABLES);
		cleared.addAll(List.of("session", "notification"));
		jdbc.sql("truncate " + String.join(", ", cleared) + " restart identity").update();
		for (Table table : backup.tables()) {
			copyIn(table);
			long rows = jdbc.sql("select count(*) from " + table.name()).query(Long.class).single();
			if (rows != table.rows().size()) {
				throw new IllegalStateException("A contagem de " + table.name() + " não confere após a restauração");
			}
		}
		for (String table : TABLES) {
			restartIdentity(table);
		}

		audit.forgetMissingAccounts();

		// Quem restaurou só aparece como autor se a mesma conta existir no backup. Senão, o usuário fica no registro.
		Long author = jdbc.sql("select id from account where id = :id and username = :username")
			.param("id", current.accountId())
			.param("username", current.username())
			.query(Long.class)
			.optional()
			.orElse(null);
		List<Change> changes = new ArrayList<>();
		changes.add(Change.of(ChangeField.BACKUP, null, backup.createdAt().toString()));
		if (author == null) {
			changes.add(Change.of(ChangeField.USERNAME, null, current.username()));
		}
		changeLog.record(author, ChangeAction.BACKUP_RESTORED, changes);
	}

	private Contents check(byte[] file) {
		if (file.length > MAX_SIZE) {
			throw tooLarge();
		}
		Contents contents = BackupFile.read(file, properties.key());
		if (!contents.version().equals(schemaVersion())) {
			throw new ApiException(HttpStatus.CONFLICT, "BACKUP_VERSION",
					"Este backup é de outra versão do sistema e não pode ser restaurado. Nada mudou no sistema.");
		}
		List<String> expected = TABLES.stream().map(this::copyCommand).toList();
		if (!contents.tables().stream().map(Table::copy).toList().equals(expected)) {
			throw new InvalidBackupException();
		}
		return contents;
	}

	static ApiException tooLarge() {
		return new ApiException(HttpStatus.CONTENT_TOO_LARGE, ApiException.FILE_TOO_LARGE,
				"O arquivo passa de " + MAX_SIZE / 1024 / 1024 + " MB e não pode ser um backup do sistema.");
	}

	private Contents dump(Instant createdAt) {
		List<Table> tables = TABLES.stream()
			.map(table -> new Table(table, copyCommand(table), copyOut(table)))
			.toList();
		return new Contents(schemaVersion(), createdAt, tables);
	}

	/** A última migração aplicada. Um backup só volta para a mesma estrutura de tabelas. */
	private String schemaVersion() {
		return jdbc.sql("select version from flyway_schema_history where success and version is not null "
				+ "order by installed_rank desc limit 1")
			.query(String.class)
			.single();
	}

	/** O comando de carga, com as colunas atuais da tabela. É o que aparece no arquivo. */
	private String copyCommand(String table) {
		return "COPY " + table + " (" + columns(table) + ") FROM stdin;";
	}

	/**
	 * As colunas que entram no arquivo. O link do calendário fica de fora: o arquivo não dá acesso à escala de
	 * ninguém, e restaurar não faz voltar um link que a pessoa já trocou. Depois de restaurar, cada um gera outro.
	 */
	private String columns(String table) {
		return String.join(", ", jdbc.sql("select column_name from information_schema.columns "
				+ "where table_schema = current_schema() and table_name = :table "
				+ "and (table_name, column_name) <> ('employee', 'calendar_token') order by ordinal_position")
			.param("table", table)
			.query(String.class)
			.list());
	}

	private List<String> copyOut(String table) {
		var writer = new StringWriter();
		try {
			pg().getCopyAPI().copyOut("COPY " + table + " (" + columns(table) + ") TO STDOUT", writer);
		}
		catch (SQLException | IOException ex) {
			throw new IllegalStateException("Falha ao copiar " + table, ex);
		}
		String data = writer.toString();
		return data.isEmpty() ? List.of() : List.of(data.substring(0, data.length() - 1).split("\n", -1));
	}

	/** Os dados entram sem passar por nenhum comando escrito no arquivo. */
	private void copyIn(Table table) {
		var data = new StringBuilder();
		table.rows().forEach(row -> data.append(row).append('\n'));
		try {
			pg().getCopyAPI().copyIn("COPY " + table.name() + " (" + columns(table.name()) + ") FROM STDIN",
					new StringReader(data.toString()));
		}
		catch (SQLException ex) {
			// Sem a mensagem do banco, que pode repetir uma linha do arquivo, com o hash de uma senha.
			throw new IllegalStateException("Falha ao restaurar " + table.name() + ", SQLState " + ex.getSQLState());
		}
		catch (IOException ex) {
			throw new IllegalStateException("Falha ao restaurar " + table.name());
		}
	}

	/** O próximo registro criado continua depois do último do backup. */
	private void restartIdentity(String table) {
		jdbc.sql("select column_name from information_schema.columns "
				+ "where table_schema = current_schema() and table_name = :table and is_identity = 'YES'")
			.param("table", table)
			.query(String.class)
			.list()
			.forEach(column -> jdbc.sql("select setval(pg_get_serial_sequence(:table, :column), coalesce(max("
					+ column + "), 0) + 1, false) from " + table)
				.param("table", table)
				.param("column", column)
				.query(Long.class)
				.single());
	}

	private PGConnection pg() {
		Connection connection = DataSourceUtils.getConnection(dataSource);
		try {
			return connection.unwrap(PGConnection.class);
		}
		catch (SQLException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private void keepCopy(byte[] content, Instant now) {
		try {
			Files.createDirectories(properties.directory());
			// Nome único, e só o usuário da API lê: o arquivo tem o hash das senhas.
			Path file = Files.createTempFile(properties.directory(), "antes-da-restauracao-" + COPY_DATE.format(now) + "-",
					".sql");
			Files.write(file, content);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Não foi possível guardar a cópia anterior à restauração", ex);
		}
	}

	record Backup(String fileName, byte[] content) {
	}

	/**
	 * @param createdAt quando o backup foi gerado
	 * @param changes registros do histórico
	 */
	record Summary(Instant createdAt, int accounts, int months, int changes) {
	}

}
