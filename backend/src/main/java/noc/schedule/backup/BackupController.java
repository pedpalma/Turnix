package noc.schedule.backup;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.io.InputStream;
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

	BackupController(BackupService backups, PasswordConfirmation passwords, SessionCookie sessionCookie) {
		this.backups = backups;
		this.passwords = passwords;
		this.sessionCookie = sessionCookie;
	}

	@Operation(summary = "Gera e baixa um backup, só para admin",
			description = "Arquivo .sql assinado, com tudo menos as sessões. Contém o hash das senhas.")
	@ApiResponse(responseCode = "200",
			content = @Content(mediaType = SQL, schema = @Schema(type = "string", format = "binary")))
	@PostMapping
	ResponseEntity<byte[]> create(@AuthenticationPrincipal CurrentAccount current) {
		Backup backup = backups.create(current);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(SQL + ";charset=UTF-8"))
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(backup.fileName()).build().toString())
			.body(backup.content());
	}

	@Operation(summary = "Confere um backup sem mudar nada, só para admin",
			description = "Confere tamanho, assinatura e versão do banco, e devolve a data e as contagens.")
	@PostMapping(path = "/verify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	Summary verify(@RequestParam MultipartFile file) {
		return backups.verify(read(file));
	}

	@Operation(summary = "Restaura um backup, só para admin",
			description = "Confere o arquivo de novo e pede a senha de quem restaura. Todas as sessões terminam.")
	@PostMapping(path = "/restore", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<Void> restore(@AuthenticationPrincipal CurrentAccount current, @RequestParam MultipartFile file,
			@RequestParam(required = false) String password) {
		byte[] content = read(file);
		// O arquivo vem antes da senha: não adianta pedi-la para um arquivo que seria recusado.
		backups.verify(content);
		passwords.confirm(current, password, "password");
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
		return ResponseEntity.status(HttpStatus.NO_CONTENT)
			.header(HttpHeaders.SET_COOKIE, sessionCookie.expired())
			.build();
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
