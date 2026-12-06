package noc.schedule.backup;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Arquivo de backup: um .sql com os dados de cada tabela no formato do COPY do Postgres, precedido da versão do
 * banco, da data e das contagens. A primeira linha assina todo o resto com HMAC-SHA256.
 * <p>
 * A leitura confere a assinatura antes de interpretar qualquer outra coisa. Mesmo assim, a restauração não executa
 * o texto do arquivo: ela só carrega os dados nas tabelas conhecidas.
 */
final class BackupFile {

	private static final String SIGNATURE = "-- assinatura: ";

	private static final String TITLE = "-- Backup da escala. Restaure pela tela Gerência, que confere a assinatura.";

	private static final String VERSION = "-- versão do banco: ";

	private static final String CREATED_AT = "-- criado em: ";

	private static final Pattern ROW_COUNT = Pattern.compile("-- linhas em ([a-z_]+): (\\d{1,9})");

	private static final String END_OF_DATA = "\\.";

	private static final String ALGORITHM = "HmacSHA256";

	private static final int SIGNATURE_LENGTH = 64;

	/**
	 * @param copy o comando que carrega a tabela, com as colunas na ordem dos dados
	 * @param rows uma linha por registro, no formato de texto do COPY
	 */
	record Table(String name, String copy, List<String> rows) {
	}

	record Contents(String version, Instant createdAt, List<Table> tables) {

		int rows(String table) {
			return tables.stream().filter(item -> item.name().equals(table)).findFirst().orElseThrow().rows().size();
		}

	}

	private BackupFile() {
	}

	static byte[] write(Contents contents, String key) {
		var body = new StringBuilder();
		body.append(TITLE).append('\n');
		body.append(VERSION).append(contents.version()).append('\n');
		body.append(CREATED_AT).append(contents.createdAt()).append('\n');
		for (Table table : contents.tables()) {
			body.append("-- linhas em ").append(table.name()).append(": ").append(table.rows().size()).append('\n');
		}
		for (Table table : contents.tables()) {
			body.append('\n').append(table.copy()).append('\n');
			table.rows().forEach(row -> body.append(row).append('\n'));
			body.append(END_OF_DATA).append('\n');
		}
		byte[] signed = body.toString().getBytes(StandardCharsets.UTF_8);
		byte[] header = (SIGNATURE + HexFormat.of().formatHex(sign(signed, key)) + "\n")
			.getBytes(StandardCharsets.US_ASCII);
		byte[] file = Arrays.copyOf(header, header.length + signed.length);
		System.arraycopy(signed, 0, file, header.length, signed.length);
		return file;
	}

	/** @throws InvalidBackupException se o arquivo não foi gerado por um servidor com esta chave ou foi alterado */
	static Contents read(byte[] file, String key) {
		int headerLength = SIGNATURE.length() + SIGNATURE_LENGTH + 1;
		if (file.length < headerLength || file[headerLength - 1] != '\n') {
			throw new InvalidBackupException();
		}
		String header = new String(file, 0, headerLength - 1, StandardCharsets.US_ASCII);
		String hex = header.substring(SIGNATURE.length());
		if (!header.startsWith(SIGNATURE) || !hex.matches("[0-9a-f]+")) {
			throw new InvalidBackupException();
		}
		byte[] signed = Arrays.copyOfRange(file, headerLength, file.length);
		if (!MessageDigest.isEqual(HexFormat.of().parseHex(hex), sign(signed, key))) {
			throw new InvalidBackupException();
		}
		try {
			return parse(decode(signed));
		}
		catch (IllegalStateException | IndexOutOfBoundsException | DateTimeParseException
				| CharacterCodingException ex) {
			// Assinado e mesmo assim fora do formato: não foi gerado por esta versão do sistema.
			throw new InvalidBackupException();
		}
	}

	private static Contents parse(String body) {
		List<String> lines = List.of(body.split("\n", -1));
		int next = 0;
		expect(lines.get(next++).equals(TITLE));
		String version = valueAfter(lines.get(next++), VERSION);
		Instant createdAt = Instant.parse(valueAfter(lines.get(next++), CREATED_AT));
		Map<String, Integer> counts = new LinkedHashMap<>();
		Matcher count;
		while ((count = ROW_COUNT.matcher(lines.get(next))).matches()) {
			expect(counts.put(count.group(1), Integer.valueOf(count.group(2))) == null);
			next++;
		}
		List<Table> tables = new ArrayList<>();
		for (var entry : counts.entrySet()) {
			expect(lines.get(next++).isEmpty());
			String copy = lines.get(next++);
			expect(copy.startsWith("COPY " + entry.getKey() + " ("));
			int end = lines.subList(next, lines.size()).indexOf(END_OF_DATA);
			expect(end == entry.getValue());
			tables.add(new Table(entry.getKey(), copy, List.copyOf(lines.subList(next, next + end))));
			next += end + 1;
		}
		// O arquivo termina com uma quebra de linha.
		expect(next == lines.size() - 1 && lines.get(next).isEmpty());
		return new Contents(version, createdAt, tables);
	}

	private static String valueAfter(String line, String prefix) {
		expect(line.startsWith(prefix));
		return line.substring(prefix.length());
	}

	private static void expect(boolean condition) {
		if (!condition) {
			throw new IllegalStateException("Backup fora do formato");
		}
	}

	private static String decode(byte[] bytes) throws CharacterCodingException {
		return StandardCharsets.UTF_8.newDecoder()
			.onMalformedInput(CodingErrorAction.REPORT)
			.onUnmappableCharacter(CodingErrorAction.REPORT)
			.decode(ByteBuffer.wrap(bytes))
			.toString();
	}

	private static byte[] sign(byte[] content, String key) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), ALGORITHM));
			return mac.doFinal(content);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
