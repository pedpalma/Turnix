package noc.schedule.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import noc.schedule.account.PasswordPolicy;
import noc.schedule.account.Role;
import noc.schedule.account.Usernames;
import noc.schedule.audit.AuditLog;
import noc.schedule.audit.AuditType;
import noc.schedule.auth.SessionService.OpenedSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Acesso")
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

	private final AuthService authService;

	private final SessionService sessionService;

	private final SessionCookie sessionCookie;

	private final AuditLog audit;

	AuthController(AuthService authService, SessionService sessionService, SessionCookie sessionCookie,
			AuditLog audit) {
		this.authService = authService;
		this.sessionService = sessionService;
		this.sessionCookie = sessionCookie;
		this.audit = audit;
	}

	@Operation(summary = "Entra e informa se é preciso trocar a senha")
	@PostMapping("/login")
	ResponseEntity<CurrentAccountResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
		OpenedSession session = authService.login(body.username(), body.password(), request.getRemoteAddr());
		return ResponseEntity.ok()
			.header(HttpHeaders.SET_COOKIE, sessionCookie.create(session.token()))
			.body(CurrentAccountResponse.of(session.account()));
	}

	@Operation(summary = "Encerra a sessão atual")
	@PostMapping("/logout")
	ResponseEntity<Void> logout(@AuthenticationPrincipal CurrentAccount current) {
		sessionService.close(current.sessionId());
		audit.record(AuditType.LOGOUT, current, null);
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, sessionCookie.expired()).build();
	}

	@Operation(summary = "Mostra a conta da sessão atual")
	@GetMapping("/me")
	CurrentAccountResponse me(@AuthenticationPrincipal CurrentAccount current) {
		return CurrentAccountResponse.of(current);
	}

	@Operation(summary = "Troca a senha e encerra as outras sessões",
			description = "A senha atual é obrigatória, menos no primeiro acesso.")
	@PutMapping("/password")
	ResponseEntity<Void> changePassword(@AuthenticationPrincipal CurrentAccount current,
			@Valid @RequestBody ChangePasswordRequest body) {
		authService.changePassword(current, body.currentPassword(), body.newPassword());
		return ResponseEntity.noContent().build();
	}

	record LoginRequest(
			@NotBlank(message = "Informe o usuário.") @Size(max = Usernames.MAX_LENGTH,
					message = "O usuário é longo demais.") String username,
			@NotBlank(message = "Informe a senha.") @Size(max = 200,
					message = "A senha é longa demais.") String password) {
	}

	record ChangePasswordRequest(@Size(max = 200, message = "A senha é longa demais.") String currentPassword,
			@NotBlank(message = "Informe a nova senha.") @Size(min = PasswordPolicy.MIN_LENGTH,
					message = "Use pelo menos {min} caracteres.") @Size(max = 200,
							message = "A senha é longa demais.") String newPassword) {
	}

	/** @param employeeId pessoa da escala; nulo para admin */
	record CurrentAccountResponse(Long id, Long employeeId, String username, String name, Role role,
			boolean mustChangePassword) {

		static CurrentAccountResponse of(CurrentAccount account) {
			return new CurrentAccountResponse(account.accountId(), account.employeeId(), account.username(),
					account.name(), account.role(), account.mustChangePassword());
		}

	}

}
