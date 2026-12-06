package noc.schedule.backup;

import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;

/** Arquivo que não foi gerado por um servidor com a mesma chave ou que foi alterado depois. */
class InvalidBackupException extends ApiException {

	InvalidBackupException() {
		super(HttpStatus.BAD_REQUEST, "BACKUP_INVALID",
				"Este arquivo não é um backup válido ou foi alterado. Nada mudou no sistema.");
	}

}
