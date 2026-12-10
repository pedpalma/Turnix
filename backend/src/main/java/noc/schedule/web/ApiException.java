package noc.schedule.web;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/** Erro previsto, com mensagem pronta para a tela e um código para o cliente decidir o que fazer. */
public class ApiException extends RuntimeException {

	/** Arquivo enviado acima do limite, recusado pelo Spring ou por quem o recebe. */
	public static final String FILE_TOO_LARGE = "FILE_TOO_LARGE";

	public static final String VALIDATION_FAILED = ProblemDetails.VALIDATION_FAILED;

	private final HttpStatus status;

	private final String code;

	private final Map<String, String> fieldErrors;

	public ApiException(HttpStatus status, String code, String message) {
		this(status, code, message, Map.of());
	}

	private ApiException(HttpStatus status, String code, String message, Map<String, String> fieldErrors) {
		super(message);
		this.status = status;
		this.code = code;
		this.fieldErrors = fieldErrors;
	}

	public static ApiException invalidField(String field, String message) {
		return new ApiException(HttpStatus.BAD_REQUEST, ProblemDetails.VALIDATION_FAILED, message,
				Map.of(field, message));
	}

	public static ApiException invalidFields(Map<String, String> errors) {
		return new ApiException(HttpStatus.BAD_REQUEST, ProblemDetails.VALIDATION_FAILED,
				ProblemDetails.INVALID_FIELDS_MESSAGE, errors);
	}

	/** O código que o site recebe, como FORBIDDEN ou VALIDATION_FAILED. */
	public String getCode() {
		return code;
	}

	ProblemDetail toProblemDetail() {
		return ProblemDetails.of(status, code, getMessage(), fieldErrors);
	}

}
