package noc.schedule.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class AccessRulesTests extends AuthTestSupport {

	/** Rota inexistente: só quem pode usar o sistema chega a saber disso. */
	private static final String ANY_OTHER_ROUTE = "/api/v1/anything";

	@Test
	void visitorsOnlyReachTheLogin() throws Exception {
		mockMvc.perform(get("/api/v1/auth/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
		mockMvc.perform(post("/api/v1/auth/logout").header("Origin", ORIGIN)).andExpect(status().isUnauthorized());
		mockMvc.perform(write(put("/api/v1/auth/password"), "{}")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(ANY_OTHER_ROUTE)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(ANY_OTHER_ROUTE).cookie(new Cookie(SessionCookie.NAME, "invented")))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void adminsAndEmployeesPassTheGeneralRule() throws Exception {
		createAdmin("admin");
		createEmployee("ana.lima", "Ana");

		for (String username : new String[] { "admin", "ana.lima" }) {
			mockMvc.perform(get(ANY_OTHER_ROUTE).cookie(sessionOf(username)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Não encontrado."));
		}
	}

	@Test
	void aProvisionalPasswordOnlyAllowsCreatingAPasswordOrLeaving() throws Exception {
		createFirstAccessEmployee("ana.lima", "Ana");
		Cookie session = sessionOf("ana.lima");

		mockMvc.perform(get(ANY_OTHER_ROUTE).cookie(session))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
		me(session).andExpect(status().isOk());
		mockMvc.perform(post("/api/v1/auth/logout").header("Origin", ORIGIN).cookie(session))
			.andExpect(status().isNoContent());
	}

	@Test
	void writesFromAnotherOriginAreRejected() throws Exception {
		createAdmin("admin");
		Cookie session = sessionOf("admin");

		mockMvc.perform(post("/api/v1/auth/logout").cookie(session)).andExpect(status().isForbidden());
		for (String origin : new String[] { "https://evil.example", "http://localhost:3000.evil.example", "null" }) {
			mockMvc.perform(post("/api/v1/auth/logout").header("Origin", origin).cookie(session))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("INVALID_ORIGIN"));
		}
		me(session).andExpect(status().isOk());
	}

	@Test
	void theApiDocumentationIsOffByDefault() throws Exception {
		mockMvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
		mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isNotFound());
	}

}
