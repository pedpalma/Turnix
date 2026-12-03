package noc.schedule.web;

import java.time.Duration;
import org.springframework.http.HttpStatus;

public class TooManyAttemptsException extends ApiException {

	private final Duration retryAfter;

	public TooManyAttemptsException(Duration retryAfter) {
		super(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Muitas tentativas. Tente de novo em "
				+ describe(retryAfter) + ".");
		this.retryAfter = retryAfter;
	}

	Duration getRetryAfter() {
		return retryAfter;
	}

	private static String describe(Duration duration) {
		long minutes = Math.ceilDiv(duration.toSeconds(), 60);
		return minutes <= 1 ? "1 minuto" : minutes + " minutos";
	}

}
