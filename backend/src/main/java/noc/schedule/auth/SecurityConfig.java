package noc.schedule.auth;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import noc.schedule.audit.AuditLog;
import noc.schedule.audit.AuditType;
import noc.schedule.config.AppProperties;
import noc.schedule.web.ApiException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication
class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AppProperties properties, SessionService sessionService,
			SessionCookie sessionCookie, AuditLog audit,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
		return http
			// O OriginFilter faz este papel.
			.csrf(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.requestCache(AbstractHttpConfigurer::disable)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.addFilterBefore(new OriginFilter(properties.origin(), exceptionResolver),
					AnonymousAuthenticationFilter.class)
			.addFilterBefore(new SessionAuthenticationFilter(sessionService, sessionCookie),
					AnonymousAuthenticationFilter.class)
			.authorizeHttpRequests(requests -> requests.dispatcherTypeMatchers(DispatcherType.ERROR)
				.permitAll()
				.requestMatchers("/actuator/health", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
				.permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/auth/login")
				.permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/calendar/*.ics")
				.permitAll()
				.requestMatchers(HttpMethod.HEAD, "/api/v1/calendar/*.ics")
				.permitAll()
				.requestMatchers("/api/v1/calendar/link")
				.hasRole("EMPLOYEE")
				.requestMatchers("/api/v1/auth/**")
				.authenticated()
				.requestMatchers("/api/v1/audit")
				.hasAnyRole("ADMIN", "HR")
				// O RH vê o que o admin vê, sem mudar nada. O backup fica só com o admin.
				.requestMatchers(HttpMethod.GET, "/api/v1/accounts/**", "/api/v1/holidays/**", "/api/v1/on-call/**",
						"/api/v1/schedule-rules")
				.hasAnyRole("ADMIN", "HR")
				.requestMatchers("/api/v1/accounts/**", "/api/v1/holidays/**", "/api/v1/on-call/**",
						"/api/v1/days/**", "/api/v1/assignments/**", "/api/v1/backups/**", "/api/v1/schedule-rules")
				.hasRole("ADMIN")
				.requestMatchers(HttpMethod.POST, "/api/v1/months/**")
				.hasRole("ADMIN")
				.requestMatchers(HttpMethod.POST, "/api/v1/swaps/*/approve")
				.hasRole("ADMIN")
				.requestMatchers(HttpMethod.GET, "/api/v1/swaps/options")
				.hasRole("EMPLOYEE")
				.requestMatchers(HttpMethod.POST, "/api/v1/swaps", "/api/v1/swaps/*/accept", "/api/v1/swaps/*/cancel")
				.hasRole("EMPLOYEE")
				.requestMatchers(HttpMethod.POST, "/api/v1/notifications/read")
				.hasAnyRole("ADMIN", "EMPLOYEE", "HR")
				.requestMatchers(HttpMethod.GET, "/api/**")
				.hasAnyRole("ADMIN", "EMPLOYEE", "HR")
				.requestMatchers("/api/**")
				.hasAnyRole("ADMIN", "EMPLOYEE")
				.anyRequest()
				.denyAll())
			.exceptionHandling(handling -> handling
				.authenticationEntryPoint((request, response, ex) -> exceptionResolver.resolveException(request,
						response, null, new UnauthenticatedException()))
				.accessDeniedHandler((request, response, ex) -> exceptionResolver.resolveException(request, response,
						null, accessDenied(request, audit))))
			.build();
	}

	private static ApiException accessDenied(HttpServletRequest request, AuditLog audit) {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof CurrentAccount account) {
			// A senha provisória é um passo do primeiro acesso, não um acesso negado.
			if (account.mustChangePassword()) {
				return new ApiException(HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED",
						"Crie a sua senha para continuar.");
			}
			audit.record(AuditType.ACCESS_DENIED, account, request.getMethod() + " " + request.getRequestURI());
		}
		return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Você não tem permissão para isso.");
	}

}
