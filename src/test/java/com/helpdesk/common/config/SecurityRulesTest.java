package com.helpdesk.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.controller.AuthController;
import com.helpdesk.auth.service.AuthService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = AuthController.class)
@Import(WebSliceTestConfig.class)
class SecurityRulesTest {

	private static final Set<UserRole> ALL = EnumSet.allOf(UserRole.class);
	private static final Set<UserRole> ADMIN = EnumSet.of(UserRole.ADMIN);
	private static final Set<UserRole> REPORTS = EnumSet.of(UserRole.ANALYST, UserRole.ADMIN);
	private static final Set<UserRole> NOT_ANALYST = EnumSet.complementOf(EnumSet.of(UserRole.ANALYST));
	private static final Set<UserRole> STAFF = EnumSet.of(UserRole.OPERATOR, UserRole.EXECUTOR, UserRole.ADMIN);
	private static final Set<UserRole> MATRIX = EnumSet.of(UserRole.OPERATOR, UserRole.ADMIN);
	private static final Set<UserRole> NONE = EnumSet.noneOf(UserRole.class);

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private AuthService authService;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	// allowed == null означает публичный путь
	private record Rule(HttpMethod method, String path, Set<UserRole> allowed) {
	}

	static Stream<Arguments> matrix() {
		List<Rule> rules = List.of(
				new Rule(HttpMethod.POST, "/api/auth/login", null),
				new Rule(HttpMethod.GET, "/api/auth/me", ALL),
				new Rule(HttpMethod.GET, "/api/admin/users", ADMIN),
				new Rule(HttpMethod.GET, "/api/admin/email-outbox", ADMIN),
				new Rule(HttpMethod.GET, "/api/reports/summary", REPORTS),
				new Rule(HttpMethod.POST, "/api/tickets/1/escalate", ADMIN),
				new Rule(HttpMethod.POST, "/api/tickets/abc/escalate", NOT_ANALYST),
				new Rule(HttpMethod.GET, "/api/tickets", NOT_ANALYST),
				new Rule(HttpMethod.GET, "/api/tickets/1", NOT_ANALYST),
				new Rule(HttpMethod.POST, "/api/tickets/1/comments", NOT_ANALYST),
				new Rule(HttpMethod.GET, "/api/attachments/1/content", NOT_ANALYST),
				new Rule(HttpMethod.GET, "/api/groups", STAFF),
				new Rule(HttpMethod.GET, "/api/users", STAFF),
				new Rule(HttpMethod.GET, "/api/priority-matrix", MATRIX),
				new Rule(HttpMethod.GET, "/api/categories", NOT_ANALYST),
				new Rule(HttpMethod.GET, "/api/notifications", NOT_ANALYST),
				new Rule(HttpMethod.POST, "/api/notifications/1/read", NOT_ANALYST),
				new Rule(HttpMethod.GET, "/api/whatever", ALL),
				new Rule(HttpMethod.GET, "/actuator/health", null),
				new Rule(HttpMethod.GET, "/v3/api-docs", null),
				new Rule(HttpMethod.GET, "/other", NONE));
		List<UserRole> subjects = new ArrayList<>();
		subjects.add(null);
		subjects.addAll(ALL);
		return rules.stream().flatMap(rule -> subjects.stream()
				.map(role -> Arguments.of(rule.method(), rule.path(), role, expected(rule, role))));
	}

	// 0 означает, что запрос прошел проверки безопасности
	private static int expected(Rule rule, UserRole role) {
		if (rule.allowed() == null) {
			return 0;
		}
		if (role == null) {
			return 401;
		}
		return rule.allowed().contains(role) ? 0 : 403;
	}

	@ParameterizedTest(name = "{0} {1} {2} -> {3}")
	@MethodSource("matrix")
	void accessRules(HttpMethod method, String path, UserRole role, int expected) throws Exception {
		MockHttpServletRequestBuilder builder = request(method, path);
		if (role != null) {
			builder.header(HttpHeaders.AUTHORIZATION, bearer(user(role, false)));
		}
		var result = mvc.perform(builder);
		if (expected == 0) {
			assertThat(result.andReturn().getResponse().getStatus()).isNotIn(401, 403);
		} else {
			result.andExpect(status().is(expected))
					.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
					.andExpect(jsonPath("$.code").value(expected == 401 ? "UNAUTHORIZED" : "FORBIDDEN"));
		}
	}

	@Test
	void passwordChangeRequired() throws Exception {
		String token = bearer(user(UserRole.ADMIN, true));

		mvc.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, token))
				.andExpect(status().isForbidden())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
		assertThat(mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, token))
				.andReturn().getResponse().getStatus()).isNotEqualTo(403);
	}

	@Test
	void roleRuleComesBeforePasswordChange() throws Exception {
		mvc.perform(get("/api/tickets").header(HttpHeaders.AUTHORIZATION, bearer(user(UserRole.ANALYST, true))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void expiredToken() throws Exception {
		JwtService past = new JwtService(WebSliceTestConfig.TEST_SECRET, 1000,
				Clock.offset(Clock.systemUTC(), Duration.ofDays(-1)));
		String token = "Bearer " + past.issue(user(UserRole.ADMIN, false)).token();

		mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, token))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
	}

	@Test
	void revokedTokenVersion() throws Exception {
		User user = user(UserRole.ADMIN, false);
		String token = bearer(user);
		user.setTokenVersion(1);

		mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, token))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void accessDeniedIsRecorded() throws Exception {
		User user = user(UserRole.OPERATOR, false);

		mvc.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, bearer(user)))
				.andExpect(status().isForbidden());

		verify(securityEventService).record(eq(SecurityEventType.ACCESS_DENIED), eq(user.getUsername()),
				eq(user.getId()), anyString());
	}

	@Test
	void apiResponsesAreNotStored() throws Exception {
		mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(user(UserRole.ADMIN, false))))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
		mvc.perform(get("/api/auth/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
	}

	private User user(UserRole role, boolean mustChangePassword) {
		return TestUsers.register(userRepository, role.ordinal() + 1, role, mustChangePassword);
	}

	private String bearer(User user) {
		return "Bearer " + jwtService.issue(user).token();
	}
}
