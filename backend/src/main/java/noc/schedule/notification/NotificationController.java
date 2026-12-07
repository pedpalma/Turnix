package noc.schedule.notification;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.notification.NotificationService.NotificationsResponse;
import noc.schedule.notification.NotificationService.ReadRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Avisos", description = "O sininho de cada conta")
@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {

	private final NotificationService notificationService;

	NotificationController(NotificationService notificationService) {
		this.notificationService = notificationService;
	}

	@Operation(summary = "Lista os avisos da conta, a começar pelo mais recente",
			description = "Traz os 30 mais recentes dos últimos 90 dias e quantos ainda não foram lidos.")
	@GetMapping
	NotificationsResponse list(@AuthenticationPrincipal CurrentAccount current) {
		return notificationService.list(current);
	}

	@Operation(summary = "Marca os avisos como lidos",
			description = "Todos os da conta até o id informado. Os que chegaram depois continuam por ler.")
	@PostMapping("/read")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void markRead(@AuthenticationPrincipal CurrentAccount current, @RequestBody(required = false) ReadRequest body) {
		notificationService.markRead(current, body);
	}

}
