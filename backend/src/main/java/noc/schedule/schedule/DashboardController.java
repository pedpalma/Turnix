package noc.schedule.schedule;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.schedule.DashboardService.DashboardResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Início")
@RestController
class DashboardController {

	private final DashboardService dashboardService;

	DashboardController(DashboardService dashboardService) {
		this.dashboardService = dashboardService;
	}

	@Operation(summary = "Mostra o que a tela inicial precisa",
			description = "Funcionários recebem só dias de meses publicados e não recebem avisos.")
	@GetMapping("/api/v1/dashboard")
	DashboardResponse show(@AuthenticationPrincipal CurrentAccount current) {
		return dashboardService.show(current);
	}

}
