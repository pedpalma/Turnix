package noc.schedule.schedule;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.YearMonth;
import noc.schedule.audit.AuditLog;
import noc.schedule.audit.AuditType;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.schedule.MonthService.CountResponse;
import noc.schedule.schedule.MonthService.MonthDetailsResponse;
import noc.schedule.schedule.MonthService.MonthResponse;
import noc.schedule.schedule.MonthService.MonthsResponse;
import noc.schedule.schedule.MonthService.Spreadsheet;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Meses")
@RestController
@RequestMapping("/api/v1/months")
class MonthController {

	private final MonthService monthService;

	private final AuditLog audit;

	MonthController(MonthService monthService, AuditLog audit) {
		this.monthService = monthService;
		this.audit = audit;
	}

	@Operation(summary = "Lista os meses em ordem", description = "Funcionários só recebem os publicados.")
	@GetMapping
	MonthsResponse list(@AuthenticationPrincipal CurrentAccount current) {
		return monthService.list(current);
	}

	@Operation(summary = "Mostra a escala de um mês",
			description = "Para funcionários, um rascunho responde 404, como se não existisse.")
	@GetMapping("/{month}")
	MonthDetailsResponse find(@AuthenticationPrincipal CurrentAccount current, @PathVariable YearMonth month) {
		return monthService.find(current, month);
	}

	@Operation(summary = "Conta fins de semana, feriados e folgas nos dois dias do fim de semana, por pessoa",
			description = "Um fim de semana conta no mês do domingo. Segue as regras de acesso da consulta do mês.")
	@GetMapping("/{month}/count")
	CountResponse count(@AuthenticationPrincipal CurrentAccount current, @PathVariable YearMonth month) {
		return monthService.count(current, month);
	}

	@Operation(summary = "Baixa a planilha do mês",
			description = "Arquivo .xlsx com a escala, o plantão e os fins de semana e feriados. Segue as regras de "
					+ "acesso da consulta do mês.")
	@ApiResponse(responseCode = "200",
			content = @Content(mediaType = MonthSpreadsheet.CONTENT_TYPE,
					schema = @Schema(type = "string", format = "binary")))
	@GetMapping("/{month}/spreadsheet")
	ResponseEntity<byte[]> spreadsheet(@AuthenticationPrincipal CurrentAccount current,
			@PathVariable YearMonth month) {
		Spreadsheet spreadsheet = monthService.spreadsheet(current, month);
		audit.record(AuditType.SPREADSHEET_EXPORTED, current, month.toString());
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(MonthSpreadsheet.CONTENT_TYPE))
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(spreadsheet.fileName()).build().toString())
			.body(spreadsheet.content());
	}

	@Operation(summary = "Cria um mês em rascunho, só para admin",
			description = "Segunda a sexta entra como trabalho, e fins de semana e feriados, como folga. O plantão já "
					+ "vem preenchido. Os meses possíveis estão em creatable, na lista.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	MonthResponse create(@AuthenticationPrincipal CurrentAccount current, @RequestBody CreateRequest body) {
		return monthService.create(current, body.month());
	}

	@Operation(summary = "Publica um mês para a equipe, só para admin",
			description = "Em ordem, a começar pelo rascunho mais antigo. Não tem volta.")
	@PostMapping("/{month}/publish")
	MonthResponse publish(@AuthenticationPrincipal CurrentAccount current, @PathVariable YearMonth month) {
		return monthService.publish(current, month);
	}

	record CreateRequest(@Schema(type = "string", example = "2030-01") YearMonth month) {
	}

}
