package noc.schedule.holiday;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.holiday.HolidayService.HolidayResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Feriados", description = "Só para admin")
@RestController
@RequestMapping("/api/v1/holidays")
class HolidayController {

	private final HolidayService holidayService;

	HolidayController(HolidayService holidayService) {
		this.holidayService = holidayService;
	}

	@Operation(summary = "Lista os feriados de um ano, com os nacionais já incluídos",
			description = "Sem o ano no pedido, vale o atual.")
	@GetMapping
	List<HolidayResponse> list(@RequestParam(required = false) Integer year) {
		return holidayService.list(year);
	}

	@Operation(summary = "Adiciona um feriado estadual, municipal ou ponto facultativo",
			description = "De amanhã até o fim do próximo ano.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	HolidayResponse add(@AuthenticationPrincipal CurrentAccount current, @RequestBody AddRequest body) {
		return holidayService.add(current, body.date(), body.name());
	}

	@Operation(summary = "Remove um feriado adicionado à mão que ainda não chegou")
	@DeleteMapping("/{date}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void remove(@AuthenticationPrincipal CurrentAccount current,
			@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		holidayService.remove(current, date);
	}

	record AddRequest(@Schema(format = "date") String date, String name) {
	}

}
