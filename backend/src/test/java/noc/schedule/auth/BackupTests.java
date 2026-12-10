package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import noc.schedule.account.Account;
import noc.schedule.backup.BackupProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

class BackupTests extends AuthTestSupport {

	private static final String BACKUPS = "/api/v1/backups";

	private static final Pattern COPY = Pattern.compile("^COPY (\\w+) ", Pattern.MULTILINE);

	@Autowired
	private BackupProperties properties;

	private Cookie admin;

	private Account ana;

	@BeforeEach
	void prepareSchedule() throws Exception {
		createAdmin("admin");
		ana = createEmployee("ana.lima", "Ana");
		createEmployee("bia.reis", "Bia");
		jdbc.update("update employee set start_date = '2026-01-01'");
		// Quinta-feira.
		clock.set(Instant.parse("2026-12-17T15:00:00Z"));
		admin = sessionOf("admin");
		perform(post("/api/v1/months"), "{\"month\": \"2026-12\"}").andExpect(status().isCreated());
		perform(post("/api/v1/months/2026-12/publish"), "").andExpect(status().isOk());
		perform(post("/api/v1/holidays"), "{\"date\": \"2026-12-24\", \"name\": \"Véspera\"}")
			.andExpect(status().isCreated());
		jdbc.update("insert into swap_request (requester_id, colleague_id, requester_date, colleague_date, status, "
				+ "created_at, answered_at) select a.employee_id, b.employee_id, '2026-12-19', '2026-12-20', "
				+ "'REJECTED_BY_COLLEAGUE', now(), now() from account a, account b "
				+ "where a.username = 'ana.lima' and b.username = 'bia.reis'");
	}

	@Test
	void onlyAdminsUseBackups() throws Exception {
		byte[] backup = download();
		createFirstAccessEmployee("caio.reis", "Caio");
		for (Cookie session : List.of(sessionOf("ana.lima"), sessionOf("caio.reis"))) {
			mockMvc.perform(write(post(BACKUPS), "").cookie(session)).andExpect(status().isForbidden());
			mockMvc.perform(upload("/verify", backup, null).cookie(session)).andExpect(status().isForbidden());
			mockMvc.perform(upload("/restore", backup, PASSWORD).cookie(session)).andExpect(status().isForbidden());
		}
		mockMvc.perform(write(post(BACKUPS), "")).andExpect(status().isUnauthorized());
		mockMvc.perform(upload("/restore", backup, PASSWORD)).andExpect(status().isUnauthorized());
		// A escrita de outra origem é recusada, como as demais.
		mockMvc.perform(post(BACKUPS).cookie(admin)).andExpect(status().isForbidden());
	}

	@Test
	void restoresEverythingAsItWas() throws Exception {
		mockMvc.perform(write(post(BACKUPS), "").cookie(admin))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Type", "application/sql;charset=UTF-8"))
			.andExpect(header().string("Content-Disposition",
					"attachment; filename=\"escala-backup-2026-12-17-1200.sql\""));
		byte[] backup = download();
		Map<String, List<String>> before = snapshot(backup);
		assertThat(before.keySet()).containsExactlyInAnyOrderElementsOf(tablesExcept("session",
				"notification", "audit_event", "flyway_schema_history"));

		// Tudo isto se perde na restauração.
		clock.set(Instant.parse("2026-12-18T15:00:00Z"));
		// A sessão termina depois de uma hora sem uso.
		admin = sessionOf("admin");
		Cookie employee = sessionOf("ana.lima");
		changePassword(employee, PASSWORD, "another-password").andExpect(status().isNoContent());
		createEmployee("caio.reis", "Caio");
		sessionOf("caio.reis");
		perform(delete("/api/v1/holidays/2026-12-24"), "").andExpect(status().isNoContent());
		perform(post("/api/v1/months"), "{\"month\": \"2027-01\"}").andExpect(status().isCreated());
		jdbc.update("insert into notification (account_id, type, text, link, created_at) select id, "
				+ "'MONTH_PUBLISHED', 'Aviso', '/', now() from account");

		verify(backup).andExpect(status().isOk())
			.andExpect(jsonPath("$.createdAt").value("2026-12-17T15:00:00Z"))
			.andExpect(jsonPath("$.accounts").value(3))
			.andExpect(jsonPath("$.months").value(1))
			.andExpect(jsonPath("$.changes").value(before.get("change_log").size()));
		restore(backup, PASSWORD).andExpect(status().isNoContent())
			.andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));

		Map<String, List<String>> after = snapshot(backup);
		List<String> restoredLog = jdbc.queryForList(
				"select id::text from change_log where action = 'BACKUP_RESTORED'", String.class);
		assertThat(restoredLog).hasSize(1);
		after.computeIfPresent("change_log", (table, rows) -> withoutEntry(rows, restoredLog.getFirst()));
		after.computeIfPresent("change_log_item",
				(table, rows) -> rows.stream().filter(row -> !row.contains("change_log_id=" + restoredLog.getFirst() + ","))
					.toList());
		assertThat(after).isEqualTo(before);
		assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isZero();
		// A auditoria fica, e cada registro aponta para a conta com o mesmo usuário no backup, se houver.
		assertThat(jdbc.queryForList("select type || ' ' || username || ' ' || coalesce(account_id::text, '-') "
				+ "from audit_event where type in ('LOGIN_SUCCEEDED', 'BACKUP_RESTORED') "
				+ "and username in ('ana.lima', 'caio.reis', 'admin') order by id", String.class))
			.containsSubsequence("LOGIN_SUCCEEDED caio.reis -", "BACKUP_RESTORED admin 1")
			.contains("LOGIN_SUCCEEDED ana.lima 2");
		assertThat(jdbc.queryForList("select type from audit_event where username = 'admin' order by id",
				String.class))
			.contains("BACKUP_DOWNLOADED", "BACKUP_VERIFIED");

		// Todas as sessões terminaram, e as senhas são as do backup.
		me(admin).andExpect(status().isUnauthorized());
		me(employee).andExpect(status().isUnauthorized());
		login("ana.lima", PASSWORD).andExpect(status().isOk());
		admin = sessionOf("admin");
		mockMvc.perform(get("/api/v1/change-log").cookie(admin))
			.andExpect(jsonPath("$.entries[0].action").value("BACKUP_RESTORED"))
			.andExpect(jsonPath("$.entries[0].author.name").value("admin"))
			.andExpect(jsonPath("$.entries[1].action").value("BACKUP_CREATED"));

		// Os próximos registros continuam depois dos do backup.
		Account caio = createEmployee("caio.reis", "Caio");
		assertThat(caio.getId()).isEqualTo(4);
	}

	@Test
	void keepsARestorableCopyOfWhatWasReplaced() throws Exception {
		byte[] backup = download();
		createEmployee("caio.reis", "Caio");
		try (Stream<Path> files = Files.list(properties.directory())) {
			files.forEach(file -> file.toFile().delete());
		}
		clock.set(Instant.parse("2026-12-18T15:00:00Z"));
		// A sessão termina depois de uma hora sem uso.
		admin = sessionOf("admin");
		restore(backup, PASSWORD).andExpect(status().isNoContent());

		List<Path> copies;
		try (Stream<Path> files = Files.list(properties.directory())) {
			copies = files.toList();
		}
		assertThat(copies).hasSize(1);
		Path copy = copies.getFirst();
		assertThat(copy.getFileName().toString()).startsWith("antes-da-restauracao-2026-12-18-120000-").endsWith(".sql");
		assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(copy))).isEqualTo("rw-------");
		admin = sessionOf("admin");
		verify(Files.readAllBytes(copy)).andExpect(status().isOk()).andExpect(jsonPath("$.accounts").value(4));
	}

	@Test
	void refusesAnAlteredFile() throws Exception {
		byte[] backup = download();
		int middle = backup.length / 2;
		for (int position : List.of(20, middle, backup.length - 2)) {
			byte[] altered = backup.clone();
			altered[position] ^= 1;
			verify(altered).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BACKUP_INVALID"))
				.andExpect(jsonPath("$.detail")
					.value("Este arquivo não é um backup válido ou foi alterado. Nada mudou no sistema."));
			restore(altered, PASSWORD).andExpect(status().isBadRequest());
		}
		verify(Arrays.copyOf(backup, backup.length - 1)).andExpect(status().isBadRequest());
		verify("qualquer coisa".getBytes(StandardCharsets.UTF_8)).andExpect(status().isBadRequest());
		verify(new byte[0]).andExpect(status().isBadRequest());
		me(admin).andExpect(status().isOk());
	}

	@Test
	void refusesAFileSignedWithAnotherKey() throws Exception {
		byte[] backup = sign(text(download()), "outra-chave-com-mais-de-trinta-e-dois-caracteres");
		verify(backup).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BACKUP_INVALID"));
	}

	@Test
	void refusesABackupOfAnotherVersion() throws Exception {
		String backup = text(download());
		byte[] other = sign(backup.replaceFirst("-- versão do banco: \\d+", "-- versão do banco: 4"),
				properties.key());
		verify(other).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BACKUP_VERSION"));
		restore(other, PASSWORD).andExpect(status().isConflict());
	}

	@Test
	void aFailureInTheMiddleChangesNothing() throws Exception {
		String backup = text(download());
		createEmployee("caio.reis", "Caio");
		Map<String, List<String>> before = snapshot(backup.getBytes(StandardCharsets.UTF_8));
		// Um dia da escala de uma pessoa que não existe: a carga para no meio, depois de outras tabelas.
		Matcher assignment = Pattern.compile("(?m)^COPY assignment .*\\n(\\d+)\\t").matcher(backup);
		assertThat(assignment.find()).isTrue();
		String broken = backup.substring(0, assignment.start(1)) + "999" + backup.substring(assignment.end(1));

		restore(sign(broken, properties.key()), PASSWORD).andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("RESTORE_FAILED"));

		assertThat(snapshot(backup.getBytes(StandardCharsets.UTF_8))).isEqualTo(before);
		me(admin).andExpect(status().isOk());
	}

	@Test
	void asksForThePasswordOfWhoRestores() throws Exception {
		byte[] backup = download();
		createEmployee("caio.reis", "Caio");
		restore(backup, "wrong-password").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").value("A senha está incorreta."));
		restore(backup, null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").value("Informe a sua senha."));
		assertThat(jdbc.queryForObject("select count(*) from employee", Integer.class)).isEqualTo(3);
		me(admin).andExpect(status().isOk());
		assertThat(jdbc.queryForList("select detail from audit_event where type = 'BACKUP_RESTORE_FAILED' order by id",
				String.class))
			.containsExactly("PASSWORD", "PASSWORD");
	}

	@Test
	void limitsWrongPasswordsLikeThePasswordChange() throws Exception {
		byte[] backup = download();
		changePassword(admin, "wrong-password", "another-password").andExpect(status().isBadRequest());
		for (int attempt = 0; attempt < 4; attempt++) {
			restore(backup, "wrong-password").andExpect(status().isBadRequest());
		}
		restore(backup, PASSWORD).andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
		assertThat(jdbc.queryForList("select type from audit_event where type like 'PASSWORD%'", String.class))
			.containsExactly("PASSWORD_BLOCKED");
	}

	@Test
	void theAuditFollowsTheAccountsThroughARestore() throws Exception {
		byte[] backup = download();
		// Ana muda de usuário, e outra conta passa a usar o antigo: a auditoria segue a conta, não o usuário.
		jdbc.update("update account set username = 'ana.souza' where username = 'ana.lima'");
		Long newAna = createEmployee("ana.lima", "Ana Lima").getId();
		login("ana.souza", PASSWORD).andExpect(status().isOk());
		login("ana.lima", PASSWORD).andExpect(status().isOk());

		restore(backup, PASSWORD).andExpect(status().isNoContent());

		assertThat(jdbc.queryForList("select username || ' ' || coalesce(account_id::text, '-') from audit_event "
				+ "where type = 'LOGIN_SUCCEEDED' and username like 'ana%' order by id", String.class))
			.containsExactly("ana.souza " + ana.getId(), "ana.lima -");
		assertThat(newAna).isNotEqualTo(ana.getId());
	}

	@Test
	void keepsWhoRestoredEvenWithoutTheAccountInTheBackup() throws Exception {
		byte[] backup = download();
		createAdmin("chefe");
		admin = sessionOf("chefe");
		restore(backup, PASSWORD).andExpect(status().isNoContent());

		admin = sessionOf("admin");
		mockMvc.perform(get("/api/v1/change-log").cookie(admin))
			.andExpect(jsonPath("$.entries[0].action").value("BACKUP_RESTORED"))
			.andExpect(jsonPath("$.entries[0].author").isEmpty())
			.andExpect(jsonPath("$.entries[0].items[?(@.field == 'USERNAME')].newValue").value(contains("chefe")));
	}

	@Test
	void doesNotGenerateABackupThatCouldNotBeRestored() throws Exception {
		Long entry = jdbc.queryForObject("insert into change_log (action, visibility, created_at) "
				+ "values ('DAY_CHANGED', 'ADMIN', now()) returning id", Long.class);
		jdbc.update("insert into change_log_item (change_log_id, field, new_value) "
				+ "select ?, 'NOTE', repeat('x', 100) || n from generate_series(1, 90000) n", entry);
		mockMvc.perform(write(post(BACKUPS), "").cookie(admin))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("BACKUP_TOO_LARGE"));
	}

	@Test
	void refusesAFileTooLarge() throws Exception {
		verify(new byte[8 * 1024 * 1024 + 1]).andExpect(status().isContentTooLarge())
			.andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
	}

	private byte[] download() throws Exception {
		return mockMvc.perform(write(post(BACKUPS), "").cookie(admin))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsByteArray();
	}

	private ResultActions verify(byte[] file) throws Exception {
		return mockMvc.perform(upload("/verify", file, null).cookie(admin));
	}

	private ResultActions restore(byte[] file, String password) throws Exception {
		return mockMvc.perform(upload("/restore", file, password).cookie(admin));
	}

	private static MockMultipartHttpServletRequestBuilder upload(String path, byte[] file, String password) {
		var request = multipart(BACKUPS + path).file(new MockMultipartFile("file", "backup.sql", "application/sql", file));
		if (password != null) {
			request.param("password", password);
		}
		return request.header("Origin", ORIGIN);
	}

	private ResultActions perform(MockHttpServletRequestBuilder request, String json) throws Exception {
		return mockMvc.perform(write(request, json).cookie(admin));
	}

	/** Todas as linhas de cada tabela do backup, em uma ordem fixa. */
	private Map<String, List<String>> snapshot(byte[] backup) {
		Map<String, List<String>> rows = new LinkedHashMap<>();
		Matcher table = COPY.matcher(text(backup));
		while (table.find()) {
			rows.put(table.group(1), jdbc.queryForList("select * from " + table.group(1))
				.stream()
				.map(Object::toString)
				.sorted()
				.toList());
		}
		return rows;
	}

	private List<String> tablesExcept(String... excluded) {
		List<String> tables = new ArrayList<>(jdbc.queryForList(
				"select table_name from information_schema.tables where table_schema = current_schema()",
				String.class));
		tables.removeAll(List.of(excluded));
		return tables;
	}

	private static List<String> withoutEntry(List<String> rows, String id) {
		return rows.stream().filter(row -> !row.startsWith("{id=" + id + ",")).toList();
	}

	private static String text(byte[] file) {
		return new String(file, StandardCharsets.UTF_8);
	}

	/** Assina de novo, como faria um servidor com esta chave. */
	private static byte[] sign(String backup, String key) throws Exception {
		String body = backup.substring(backup.indexOf('\n') + 1);
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		String signature = HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
		return ("-- assinatura: " + signature + "\n" + body).getBytes(StandardCharsets.UTF_8);
	}

}
