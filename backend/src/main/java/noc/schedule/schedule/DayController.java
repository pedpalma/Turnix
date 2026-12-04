package noc.schedule.schedule;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.schedule.DayService.DayChange;
import noc.schedule.schedule.DayService.PeriodChange;
import noc.schedule.schedule.DayService.SpecialDaysChange;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Edição da escala", description = "Só para admin")
@RestController
@RequestMapping("/api/v1")
class DayController {

	private final DayService dayService;

	DayController(DayService dayService) {
		this.dayService = dayService;
	}

	@Operation(summary = "Muda as situações, o plantão e a observação de um dia",
			description = "Recebe o dia completo e a versão que veio na consulta do mês. Se o dia mudou depois dela, "
					+ "responde 409 e nada muda.")
	@PutMapping("/days/{date}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void change(@AuthenticationPrincipal CurrentAccount current,
			@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date, @RequestBody DayChange body) {
		dayService.change(current, date, body);
	}

	@Operation(summary = "Distribui trabalho e folga em vários fins de semana e feriados",
			description = "Recebe só as situações que mudam, com a versão de cada dia. Se um deles mudou depois da "
					+ "consulta, responde 409 e nada muda. Férias e ausências não mudam por aqui.")
	@PatchMapping("/assignments")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changeSpecialDays(@AuthenticationPrincipal CurrentAccount current, @RequestBody SpecialDaysChange body) {
		dayService.changeSpecialDays(current, body);
	}

	@Operation(summary = "Lança férias ou ausência entre duas datas, ou volta ao padrão",
			description = "Vale para todos os dias em que a pessoa faz parte da equipe, inclusive fins de semana e "
					+ "feriados. Férias e ausências podem ir até o fim do próximo ano e criam em rascunho os meses que "
					+ "faltam. A volta ao padrão só alcança meses já criados.")
	@PostMapping("/assignments/period")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changePeriod(@AuthenticationPrincipal CurrentAccount current, @RequestBody PeriodChange body) {
		dayService.changePeriod(current, body);
	}

}
