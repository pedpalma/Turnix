package noc.schedule.backup;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.io.InputStream;
import noc.schedule.audit.AuditLog;
import noc.schedule.audit.AuditType;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.auth.PasswordConfirmation;
import noc.schedule.auth.SessionCookie;
import noc.schedule.backup.BackupService.Backup;
import noc.schedule.backup.BackupService.Summary;
import noc.schedule.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Backup")
@RestController
@RequestMapping("/api/v1/backups")
class BackupController {

	private static final Logger log = LoggerFactory.getLogger(BackupController.class);

	private static final String SQL = "application/sql";

	private final BackupService backups;

	private final PasswordConfirmation passwords;

	private final SessionCookie sessionCookie;

	private final AuditLog audit;

	BackupController(BackupService backups, PasswordConfirmation passwords, SessionCookie sessionCookie,
			AuditLog audit) {
		this.backups = backups;
		this.passwords = passwords;
		this.sessionCookie = sessionCookie;
		this.audit = audit;
	}

	@Operation(summary = "Gera e baixa um backup, só para admin",
			description = "Arquivo .sql assinado, com tudo menos as sessões. Contém o hash das senhas.")
	@ApiResponse(responseCode = "200",
			content = @Content(mediaType = SQL, schema = @Schema(type = "string", format = "binary")))
	@PostMapping
	ResponseEntity<byte[]> create(@AuthenticationPrincipal CurrentAccount current) {
		Backup backup = backups.create(current);
		audit.record(AuditType.BACKUP_DOWNLOADED, current, null);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(SQL + ";charset=UTF-8"))
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(backup.fileName()).build().toString())
			.body(backup.content());
	}

	@Operation(summary = "Confere um backup sem mudar nada, só para admin",
			description = "Confere tamanho, assinatura e versão do banco, e devolve a data e as contagens.")
	@PostMapping(path = "/verify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	Summary verify(@AuthenticationPrincipal CurrentAccount current, @RequestParam MultipartFile file) {
		try {
			Summary summary = backups.verify(read(file));
			audit.record(AuditType.BACKUP_VERIFIED, current, "VALID");
			return summary;
		}
		catch (ApiException ex) {
			audit.record(AuditType.BACKUP_VERIFIED, current, ex.getCode());
			throw ex;
		}
	}

	@Operation(summary = "Restaura um backup, só para admin",
			description = "Confere o arquivo de novo e pede a senha de quem restaura. Todas as sessões terminam.")
	@PostMapping(path = "/restore", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<Void> restore(@AuthenticationPrincipal CurrentAccount current, @RequestParam MultipartFile file,
			@RequestParam(required = false) String password) {
		byte[] content;
		try {
			content = read(file);
			// O arquivo vem antes da senha: não adianta pedi-la para um arquivo que seria recusado.
			backups.verify(content);
		}
		catch (ApiException ex) {
			audit.record(AuditType.BACKUP_RESTORE_FAILED, current, ex.getCode());
			throw ex;
		}
		try {
			passwords.confirm(current, password, "password");
		}
		catch (ApiException ex) {
			// Senha errada ou em branco; o bloqueio por tentativas fica com o próprio código.
			boolean wrongPassword = ex.getCode().equals(ApiException.VALIDATION_FAILED);
			audit.record(AuditType.BACKUP_RESTORE_FAILED, current, wrongPassword ? "PASSWORD" : ex.getCode());
			throw ex;
		}
		try {
			restore(current, content);
		}
		catch (ApiException ex) {
			audit.record(AuditType.BACKUP_RESTORE_FAILED, current, ex.getCode());
			throw ex;
		}
		// Quem restaurou pode não estar no backup.
		audit.record(AuditType.BACKUP_RESTORED,
				backups.accountExists(current.accountId()) ? current.accountId() : null, current.username(), null);
		return ResponseEntity.status(HttpStatus.NO_CONTENT)
			.header(HttpHeaders.SET_COOKIE, sessionCookie.expired())
			.build();
	}

	private void restore(CurrentAccount current, byte[] content) {
		try {
			backups.restore(current, content);
		}
		catch (ApiException ex) {
			throw ex;
		}
		catch (RuntimeException ex) {
			// A transação já foi desfeita.
			log.error("Restore failed", ex);
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "RESTORE_FAILED",
					"Não foi possível restaurar o backup. Nada mudou no sistema.");
		}
	}

	private static byte[] read(MultipartFile file) {
		if (file.getSize() > BackupService.MAX_SIZE) {
			throw BackupService.tooLarge();
		}
		try (InputStream input = file.getInputStream()) {
			return input.readNBytes(BackupService.MAX_SIZE + 1);
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
