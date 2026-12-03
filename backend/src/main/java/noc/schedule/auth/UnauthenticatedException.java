package noc.schedule.auth;

import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;

class UnauthenticatedException extends ApiException {

	UnauthenticatedException() {
		super(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Entre para continuar.");
	}

}
