package noc.schedule.swap;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.swap.SwapService.NewSwap;
import noc.schedule.swap.SwapService.SwapOptions;
import noc.schedule.swap.SwapService.SwapResponse;
import noc.schedule.swap.SwapService.SwapsResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Trocas", description = "Pedidas por funcionários, aceitas pelo colega e aprovadas pela gerência")
@RestController
@RequestMapping("/api/v1/swaps")
class SwapController {

	private final SwapService swapService;

	SwapController(SwapService swapService) {
		this.swapService = swapService;
	}

	@Operation(summary = "Lista as trocas abertas ou as concluídas",
			description = "O admin vê todas; o funcionário, só as dele. Cada troca traz o que a conta pode fazer com "
					+ "ela agora. Uma troca aberta com um dia que já chegou aparece como INVALIDATED. Para a página "
					+ "seguinte, mande em after o next da anterior.")
	@GetMapping
	SwapsResponse list(@AuthenticationPrincipal CurrentAccount current,
			@RequestParam(defaultValue = "open") String state, @RequestParam(required = false) String after) {
		return swapService.list(current, state, after);
	}

	@Operation(summary = "Dias e colegas possíveis para pedir uma troca",
			description = "Sem date, traz os dias que a pessoa pode oferecer: fins de semana e feriados de trabalho, "
					+ "e dias úteis com uma troca possível na mesma semana. Com date, também os colegas de folga nele e "
					+ "os dias que cada um pode dar em troca, do mesmo tipo.")
	@GetMapping("/options")
	SwapOptions options(@AuthenticationPrincipal CurrentAccount current,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		return swapService.options(current, date);
	}

	@Operation(summary = "Pede uma troca", description = "A troca fica esperando o colega.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	SwapResponse create(@AuthenticationPrincipal CurrentAccount current, @RequestBody NewSwap body) {
		return swapService.create(current, body);
	}

	@Operation(summary = "O colega aceita",
			description = "Confere a escala de novo. Se ela mudou ou um dos dias chegou, a troca deixa de valer e a "
					+ "resposta é 409, com o código SWAP_INVALIDATED.")
	@PostMapping("/{id}/accept")
	SwapResponse accept(@AuthenticationPrincipal CurrentAccount current, @PathVariable Long id) {
		return swapService.accept(current, id);
	}

	@Operation(summary = "A gerência aprova e muda a escala",
			description = "Confere a escala de novo, como ao aceitar, e muda os dois dias das duas pessoas de uma vez.")
	@PostMapping("/{id}/approve")
	SwapResponse approve(@AuthenticationPrincipal CurrentAccount current, @PathVariable Long id) {
		return swapService.approve(current, id);
	}

	@Operation(summary = "Recusa a troca",
			description = "O colega, enquanto ela espera por ele; a gerência, depois que o colega aceitou.")
	@PostMapping("/{id}/reject")
	SwapResponse reject(@AuthenticationPrincipal CurrentAccount current, @PathVariable Long id) {
		return swapService.reject(current, id);
	}

	@Operation(summary = "Quem pediu cancela", description = "Enquanto a troca estiver aberta.")
	@PostMapping("/{id}/cancel")
	SwapResponse cancel(@AuthenticationPrincipal CurrentAccount current, @PathVariable Long id) {
		return swapService.cancel(current, id);
	}

}
