package noc.schedule.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Optional;
import noc.schedule.config.AppProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

@Component
public class SessionCookie {

	static final String NAME = "session";

	private final boolean secure;

	SessionCookie(AppProperties properties) {
		this.secure = properties.secureCookie();
	}

	Optional<String> read(HttpServletRequest request) {
		return Optional.ofNullable(WebUtils.getCookie(request, NAME)).map(Cookie::getValue);
	}

	String create(String token) {
		return build(token, SessionService.IDLE_LIMIT);
	}

	public String expired() {
		return build("", Duration.ZERO);
	}

	private String build(String value, Duration maxAge) {
		return ResponseCookie.from(NAME, value)
			.httpOnly(true)
			.secure(secure)
			.sameSite("Lax")
			.path("/api")
			.maxAge(maxAge)
			.build()
			.toString();
	}

}
