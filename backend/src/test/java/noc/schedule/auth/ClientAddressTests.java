package noc.schedule.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import noc.schedule.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Usa o servidor de verdade, porque é ele que interpreta o X-Forwarded-For. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ClientAddressTests {

	@LocalServerPort
	private int port;

	@Autowired
	private JdbcClient jdbc;

	private final HttpClient client = HttpClient.newHttpClient();

	@Test
	void theLimitUsesTheAddressGivenByTheProxy() throws Exception {
		for (int i = 0; i < 5; i++) {
			assertThat(failedLoginFrom("203.0.113.1")).isEqualTo(401);
		}

		assertThat(failedLoginFrom("203.0.113.1")).isEqualTo(429);
		assertThat(failedLoginFrom("203.0.113.2")).isEqualTo(401);
		// Um endereço inventado pelo cliente fica à esquerda do que o proxy acrescenta.
		assertThat(failedLoginFrom("198.51.100.7, 203.0.113.1")).isEqualTo(429);
	}

	@Test
	void theAuditKeepsTheAddressGivenByTheProxy() throws Exception {
		assertThat(failedLoginFrom("198.51.100.9, 203.0.113.9")).isEqualTo(401);
		assertThat(jdbc.sql("select ip from audit_event where type = 'LOGIN_FAILED' order by id desc limit 1")
			.query(String.class)
			.single()).isEqualTo("203.0.113.9");
	}

	private int failedLoginFrom(String forwardedFor) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/auth/login"))
			.header("Origin", "http://localhost:3000")
			.header("Content-Type", "application/json")
			.header("X-Forwarded-For", forwardedFor)
			.POST(BodyPublishers.ofString("{\"username\": \"nobody\", \"password\": \"wrong-password\"}"))
			.build();
		return client.send(request, BodyHandlers.discarding()).statusCode();
	}

}
