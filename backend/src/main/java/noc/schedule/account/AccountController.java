package noc.schedule.account;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.DayOfWeek;
import java.util.List;
import noc.schedule.account.AccountService.AccountAccess;
import noc.schedule.auth.CurrentAccount;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Contas", description = "Só para admin")
@RestController
@RequestMapping("/api/v1/accounts")
class AccountController {

	private final AccountService accountService;

	AccountController(AccountService accountService) {
		this.accountService = accountService;
	}

	@Operation(summary = "Lista as contas, com as ativas primeiro")
	@GetMapping
	List<AccountResponse> list() {
		return accountService.list();
	}

	@Operation(summary = "Cria uma conta e mostra a senha provisória uma única vez",
			description = "Sem senha no pedido, o sistema sorteia uma. O nome é obrigatório para funcionário e não "
					+ "existe para admin.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	AccountAccess create(@AuthenticationPrincipal CurrentAccount current, @RequestBody CreateRequest body) {
		return accountService.create(current, body.role(), body.username(), body.name(), body.fixedDayOff(),
				body.provisionalPassword());
	}

	@Operation(summary = "Muda o usuário, o nome na escala e a folga fixa",
			description = "Substitui os três valores: mande sempre a folga fixa de um funcionário, ou ela é "
					+ "apagada. Com a folga fixa ligada, um dia novo muda os rascunhos a partir de hoje. Os meses "
					+ "publicados não mudam.")
	@PutMapping("/{id}")
	AccountResponse update(@AuthenticationPrincipal CurrentAccount current, @PathVariable Long id,
			@RequestBody UpdateRequest body) {
		return accountService.update(current, id, body.username(), body.name(), body.fixedDayOff());
	}

	@Operation(summary = "Cria outra senha provisória e encerra as sessões da conta",
			description = "Sem senha no pedido, o sistema sorteia uma. Não vale para a própria conta.")
	@PostMapping("/{id}/password")
	AccountAccess resetPassword(@AuthenticationPrincipal CurrentAccount current, @PathVariable Long id,
			@RequestBody(required = false) ResetPasswordRequest body) {
		return accountService.resetPassword(current, id, body == null ? null : body.provisionalPassword());
	}

	@Operation(summary = "Desativa a conta e encerra as sessões dela",
			description = "Não vale para a própria conta. Por isso, sempre resta um admin ativo.")
	@PostMapping("/{id}/deactivate")
	AccountResponse deactivate(@AuthenticationPrincipal CurrentAccount current, @PathVariable Long id) {
		return accountService.deactivate(current, id);
	}

	@Operation(summary = "Reativa a conta, com a mesma senha")
	@PostMapping("/{id}/reactivate")
	AccountResponse reactivate(@AuthenticationPrincipal CurrentAccount current, @PathVariable Long id) {
		return accountService.reactivate(current, id);
	}

	/** @param fixedDayOff dia útil de folga fixa, só para funcionário; nulo para nenhum */
	record CreateRequest(@Schema(implementation = Role.class) String role, String username, String name,
			@Schema(implementation = DayOfWeek.class) String fixedDayOff, String provisionalPassword) {
	}

	/**
	 * Substitui os três valores da conta.
	 *
	 * @param fixedDayOff dia útil de folga fixa, só para funcionário; nulo ou ausente para nenhum, o que apaga o
	 * dia que havia
	 */
	record UpdateRequest(String username, String name,
			@Schema(implementation = DayOfWeek.class, nullable = true,
					description = "Nulo ou ausente para nenhum: apaga o dia que havia.") String fixedDayOff) {
	}

	record ResetPasswordRequest(String provisionalPassword) {
	}

}
