package noc.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Erros fora dos controllers, que só o servidor de verdade encaminha para a resposta final. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ErrorResponseTests {

	@LocalServerPort
	private int port;

	@Autowired
	private PostgreSQLContainer postgres;

	private final HttpClient client = HttpClient.newHttpClient();

	@Test
	void requestsRefusedByTheFirewallFollowTheErrorFormat() throws Exception {
		assertProblem(get("/api/v1//auth/me"), 400, "INVALID_REQUEST");
	}

	@Test
	@DirtiesContext
	void failuresInTheSessionFilterFollowTheErrorFormat() throws Exception {
		postgres.stop();

		assertProblem(get("/api/v1/auth/me"), 500, "INTERNAL_ERROR");
	}

	private static void assertProblem(HttpResponse<String> response, int status, String code) {
		assertThat(response.statusCode()).isEqualTo(status);
		assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
		assertThat(response.body()).contains("\"code\":\"" + code + "\"").doesNotContain("timestamp");
	}

	private HttpResponse<String> get(String path) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
			.header("Cookie", "session=any")
			.build();
		return client.send(request, BodyHandlers.ofString());
	}

}
