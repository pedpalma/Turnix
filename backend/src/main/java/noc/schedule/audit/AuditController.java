package noc.schedule.audit;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import noc.schedule.audit.AuditReader.AuditResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auditoria")
@RestController
@RequestMapping("/api/v1/audit")
class AuditController {

	private final AuditReader reader;

	AuditController(AuditReader reader) {
		this.reader = reader;
	}

	@Operation(summary = "Lista a auditoria, a começar pelo mais recente, só para admin e RH",
			description = "Logins, saídas, trocas da própria senha, bloqueios por tentativas, backups, links do "
					+ "calendário, planilhas e acessos negados, com IP e navegador. Guardados por um ano.")
	@GetMapping
	AuditResponse find(@RequestParam(required = false) Long account, @RequestParam(required = false) AuditType type,
			@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
			@RequestParam(defaultValue = "1") int page) {
		return reader.find(account, type, from, to, page);
	}

}
