package noc.schedule.calendar;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import noc.schedule.audit.AuditLog;
import noc.schedule.audit.AuditType;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.calendar.CalendarService.LinkResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Calendário", description = "A escala de cada pessoa em um link para assinar no calendário")
@RestController
@RequestMapping("/api/v1/calendar")
class CalendarController {

	static final MediaType CALENDAR = MediaType.parseMediaType("text/calendar;charset=UTF-8");

	private final CalendarService calendarService;

	private final AuditLog audit;

	CalendarController(CalendarService calendarService, AuditLog audit) {
		this.calendarService = calendarService;
		this.audit = audit;
	}

	@Operation(summary = "Mostra o link do calendário de quem entrou",
			description = "Só para funcionários. O caminho é nulo enquanto a pessoa não gerou um link.")
	@GetMapping("/link")
	LinkResponse link(@AuthenticationPrincipal CurrentAccount current) {
		return calendarService.link(current);
	}

	@Operation(summary = "Gera outro link do calendário", description = "O anterior deixa de funcionar na hora.")
	@PostMapping("/link")
	LinkResponse renew(@AuthenticationPrincipal CurrentAccount current) {
		boolean replaced = calendarService.link(current).path() != null;
		LinkResponse link = calendarService.renew(current);
		audit.record(replaced ? AuditType.CALENDAR_LINK_REPLACED : AuditType.CALENDAR_LINK_CREATED, current, null);
		return link;
	}

	@Operation(summary = "O calendário de uma pessoa, no formato iCalendar",
			description = "Aberto para quem tem o link, sem sessão. Traz só os dias dessa pessoa em meses publicados: "
					+ "trabalho em fim de semana ou feriado, folga em dia de semana, férias, ausência e plantão.")
	@GetMapping("/{token}.ics")
	ResponseEntity<String> feed(@PathVariable String token) {
		return ResponseEntity.ok()
			.contentType(CALENDAR)
			.cacheControl(CacheControl.noStore())
			.body(calendarService.feed(token));
	}

}
