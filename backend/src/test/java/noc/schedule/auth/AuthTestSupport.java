package noc.schedule.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import noc.schedule.MutableClock;
import noc.schedule.TestcontainersConfiguration;
import noc.schedule.account.Account;
import noc.schedule.account.AccountRepository;
import noc.schedule.account.Employee;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, AuthTestSupport.ClockConfiguration.class })
abstract class AuthTestSupport {

	static final String ORIGIN = "http://localhost:3000";

	static final String PASSWORD = "correct-password";

	@Autowired
	MockMvc mockMvc;

	@Autowired
	MutableClock clock;

	@Autowired
	AttemptLimiter limiter;

	@Autowired
	AccountRepository accounts;

	@Autowired
	PasswordEncoder passwordEncoder;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	jakarta.persistence.EntityManager entityManager;

	@BeforeEach
	void resetState() {
		jdbc.execute("truncate session, account, employee, holiday, schedule_month restart identity cascade");
		jdbc.execute("truncate audit_event restart identity");
		jdbc.update("update schedule_rules set fixed_days_off = false");
		clock.reset();
		limiter.clear();
	}

	Account createAdmin(String username) {
		Account account = Account.admin(username, passwordEncoder.encode("provisional"));
		account.changePassword(passwordEncoder.encode(PASSWORD));
		return accounts.save(account);
	}

	Account createHr(String username) {
		Account account = Account.hr(username, passwordEncoder.encode("provisional"));
		account.changePassword(passwordEncoder.encode(PASSWORD));
		return accounts.save(account);
	}

	Account createEmployee(String username, String name) {
		Account account = newEmployee(username, name);
		account.changePassword(passwordEncoder.encode(PASSWORD));
		return accounts.save(account);
	}

	/** Conta no primeiro acesso, com {@link #PASSWORD} como senha provisória. */
	Account createFirstAccessEmployee(String username, String name) {
		return accounts.save(newEmployee(username, name));
	}

	private Account newEmployee(String username, String name) {
		Employee employee = new Employee(name, LocalDate.of(2027, 1, 1));
		transaction.executeWithoutResult(status -> entityManager.persist(employee));
		return Account.employee(username, passwordEncoder.encode(PASSWORD), employee);
	}

	ResultActions login(String username, String password) throws Exception {
		return mockMvc.perform(write(post("/api/v1/auth/login"), """
				{"username": "%s", "password": "%s"}
				""".formatted(username, password)));
	}

	Cookie sessionOf(String username) throws Exception {
		return login(username, PASSWORD).andReturn().getResponse().getCookie(SessionCookie.NAME);
	}

	ResultActions me(Cookie session) throws Exception {
		return mockMvc.perform(get("/api/v1/auth/me").cookie(session));
	}

	ResultActions changePassword(Cookie session, String currentPassword, String newPassword) throws Exception {
		String current = currentPassword == null ? "null" : "\"" + currentPassword + "\"";
		return mockMvc.perform(write(put("/api/v1/auth/password"), """
				{"currentPassword": %s, "newPassword": "%s"}
				""".formatted(current, newPassword)).cookie(session));
	}

	static MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request, String json) {
		return request.header("Origin", ORIGIN).contentType(MediaType.APPLICATION_JSON).content(json);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class ClockConfiguration {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock();
		}

	}

}
