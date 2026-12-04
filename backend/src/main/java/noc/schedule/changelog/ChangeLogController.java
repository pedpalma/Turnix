package noc.schedule.changelog;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.changelog.ChangeLogReader.ChangeLogResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Histórico")
@RestController
@RequestMapping("/api/v1/change-log")
class ChangeLogController {

	private final ChangeLogReader reader;

	ChangeLogController(ChangeLogReader reader) {
		this.reader = reader;
	}

	@Operation(summary = "Lista as mudanças, a começar pela mais recente",
			description = "Funcionários só recebem as da escala publicada. Com uma conta no pedido, vêm só as "
					+ "mudanças feitas por ela.")
	@GetMapping
	ChangeLogResponse find(@AuthenticationPrincipal CurrentAccount current, @RequestParam(required = false) Long account,
			@RequestParam(defaultValue = "1") int page) {
		return reader.find(current, account, page);
	}

}
