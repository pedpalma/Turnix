package noc.schedule.auth;

import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;

public class UnauthenticatedException extends ApiException {

	public UnauthenticatedException() {
		super(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Entre para continuar.");
	}

}
