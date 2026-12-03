package noc.schedule.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Identifica a conta pelo cookie da sessão. Sem sessão válida, o pedido segue como visitante. */
class SessionAuthenticationFilter extends OncePerRequestFilter {

	private final SessionService sessionService;

	private final SessionCookie sessionCookie;

	SessionAuthenticationFilter(SessionService sessionService, SessionCookie sessionCookie) {
		this.sessionService = sessionService;
		this.sessionCookie = sessionCookie;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		sessionCookie.read(request).ifPresent(token -> sessionService.authenticate(token).ifPresent(session -> {
			if (session.extended()) {
				response.addHeader(HttpHeaders.SET_COOKIE, sessionCookie.create(token));
			}
			authenticate(session.account());
		}));
		chain.doFilter(request, response);
	}

	private static void authenticate(CurrentAccount account) {
		// Com senha provisória, a conta não recebe o papel e só alcança as rotas abertas a qualquer sessão.
		List<GrantedAuthority> authorities = account.mustChangePassword() ? List.of()
				: List.of(new SimpleGrantedAuthority("ROLE_" + account.role()));
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(account, null, authorities));
		SecurityContextHolder.setContext(context);
	}

}
