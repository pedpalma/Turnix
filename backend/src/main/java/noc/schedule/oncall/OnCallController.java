package noc.schedule.oncall;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.oncall.OnCallService.RotationResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Plantão", description = "Só para admin")
@RestController
@RequestMapping("/api/v1/on-call/rotation")
class OnCallController {

	private final OnCallService onCallService;

	OnCallController(OnCallService onCallService) {
		this.onCallService = onCallService;
	}

	@Operation(summary = "Mostra a ordem do plantão, a começar por quem fica na próxima semana")
	@GetMapping
	RotationResponse rotation() {
		return onCallService.rotation();
	}

	@Operation(summary = "Troca a ordem do plantão a partir da próxima segunda-feira",
			description = "Recebe a ordem completa, com pelo menos uma pessoa, e a que estava na tela. "
					+ "Se esta não for mais a atual, nada muda.")
	@PutMapping
	RotationResponse change(@AuthenticationPrincipal CurrentAccount current, @RequestBody ChangeRequest body) {
		return onCallService.change(current, body.seenEmployeeIds(), body.employeeIds());
	}

	record ChangeRequest(List<Long> seenEmployeeIds, List<Long> employeeIds) {
	}

}
