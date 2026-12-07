package noc.schedule.backup;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param key assina os backups. Um backup só pode ser restaurado por um servidor com a mesma chave.
 * @param directory onde fica a cópia do estado anterior a cada restauração
 */
@ConfigurationProperties("app.backup")
public record BackupProperties(String key, Path directory) {

	static final int MIN_KEY_LENGTH = 32;

	/** Sem mostrar o valor: a chave não pode aparecer no log. */
	public BackupProperties {
		if (key == null || key.strip().length() < MIN_KEY_LENGTH) {
			throw new IllegalStateException(
					"Defina BACKUP_KEY com pelo menos " + MIN_KEY_LENGTH + " caracteres, por exemplo com openssl rand -base64 32");
		}
		if (directory == null) {
			throw new IllegalStateException("Defina o diretório das cópias anteriores às restaurações");
		}
	}

}
