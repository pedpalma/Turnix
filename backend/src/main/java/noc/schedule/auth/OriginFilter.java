package noc.schedule.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import noc.schedule.web.ApiException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Recusa escritas que não partem do próprio site, para outra página não agir em nome de quem está logado. */
class OriginFilter extends OncePerRequestFilter {

	private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS");

	private final String allowedOrigin;

	private final HandlerExceptionResolver exceptionResolver;

	OriginFilter(String allowedOrigin, HandlerExceptionResolver exceptionResolver) {
		this.allowedOrigin = allowedOrigin;
		this.exceptionResolver = exceptionResolver;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (READ_METHODS.contains(request.getMethod())
				|| allowedOrigin.equals(request.getHeader(HttpHeaders.ORIGIN))) {
			chain.doFilter(request, response);
			return;
		}
		exceptionResolver.resolveException(request, response, null,
				new ApiException(HttpStatus.FORBIDDEN, "INVALID_ORIGIN", "Pedido recusado: origem não permitida."));
	}

}
