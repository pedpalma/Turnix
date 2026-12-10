package noc.schedule.schedule;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.schedule.ScheduleRulesService.RulesResponse;
import noc.schedule.web.ApiException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Regras da escala", description = "Só para admin")
@RestController
@RequestMapping("/api/v1/schedule-rules")
class ScheduleRulesController {

	private final ScheduleRulesService rulesService;

	ScheduleRulesController(ScheduleRulesService rulesService) {
		this.rulesService = rulesService;
	}

	@Operation(summary = "Mostra as regras usadas para montar a escala")
	@GetMapping
	RulesResponse show() {
		return rulesService.show();
	}

	@Operation(summary = "Liga ou desliga a folga fixa",
			description = "Muda os meses em rascunho a partir de hoje, só nos dias que continuam como o padrão "
					+ "anterior os deixou. Os meses publicados não mudam.")
	@PutMapping
	RulesResponse update(@AuthenticationPrincipal CurrentAccount current, @RequestBody UpdateRequest body) {
		if (body.fixedDaysOff() == null) {
			throw ApiException.invalidField("fixedDaysOff", "Informe se a folga fixa fica ligada.");
		}
		return rulesService.update(current, body.fixedDaysOff());
	}

	record UpdateRequest(Boolean fixedDaysOff) {
	}

}
