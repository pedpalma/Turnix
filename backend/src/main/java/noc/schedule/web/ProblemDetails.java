package noc.schedule.web;

import java.util.Map;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

final class ProblemDetails {

	static final String VALIDATION_FAILED = "VALIDATION_FAILED";

	static final String INVALID_FIELDS_MESSAGE = "Confira os campos destacados.";

	private ProblemDetails() {
	}

	/** Problema genérico para erros que não têm mensagem própria. */
	static ProblemDetail of(HttpStatusCode status) {
		if (status.is5xxServerError()) {
			return of(status, "INTERNAL_ERROR", "Algo deu errado. Tente de novo em instantes.", Map.of());
		}
		return switch (status.value()) {
			case 404 -> of(status, "NOT_FOUND", "Não encontrado.", Map.of());
			case 405 -> of(status, "METHOD_NOT_ALLOWED", "Operação não permitida.", Map.of());
			default -> of(status, "INVALID_REQUEST", "Não foi possível entender o pedido.", Map.of());
		};
	}

	static ProblemDetail of(HttpStatusCode status, String code, String detail, Map<String, String> fieldErrors) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("code", code);
		if (!fieldErrors.isEmpty()) {
			problem.setProperty("errors", fieldErrors);
		}
		return problem;
	}

}
