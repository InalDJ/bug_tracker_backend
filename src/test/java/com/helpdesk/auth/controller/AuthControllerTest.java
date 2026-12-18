package com.helpdesk.auth.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.AuthService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.TooManyAttemptsException;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = AuthController.class)
@Import(WebSliceTestConfig.class)
class AuthControllerTest {

	private static final String CREDENTIALS = "{\"username\":\"ivanov\",\"password\":\"Secret2026\"}";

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

	@Test
	void loginValidatesFields() throws Exception {
		mvc.perform(json(post("/api/auth/login"), "{\"username\":\" \",\"password\":\"\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[?(@.field=='username')].message").value("Укажите логин"))
				.andExpect(jsonPath("$.errors[?(@.field=='password')].message").value("Укажите пароль"));
	}

	@Test
	void invalidCredentialsAsProblem() throws Exception {
		when(authService.login(any())).thenThrow(
				new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Неверный логин или пароль"));

		mvc.perform(json(post("/api/auth/login"), CREDENTIALS))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
	}

	@Test
	void tooManyAttemptsHasRetryAfter() throws Exception {
		when(authService.login(any())).thenThrow(new TooManyAttemptsException(120));

		mvc.perform(json(post("/api/auth/login"), CREDENTIALS))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "120"))
				.andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
	}

	@Test
	void loginNeedsNoToken() throws Exception {
		mvc.perform(json(post("/api/auth/login"), CREDENTIALS)).andExpect(status().isOk());
	}

	@Test
	void meAndChangePasswordNeedToken() throws Exception {
		mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
		mvc.perform(json(post("/api/auth/change-password"), "{}")).andExpect(status().isUnauthorized());
	}

	@Test
	void changePasswordValidatesNewPassword() throws Exception {
		var user = TestUsers.register(userRepository, 1, UserRole.REQUESTER, false);
		String token = "Bearer " + jwtService.issue(user).token();

		mvc.perform(json(post("/api/auth/change-password"), "{\"currentPassword\":\"a\",\"newPassword\":\"short\"}")
						.header(HttpHeaders.AUTHORIZATION, token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[?(@.field=='newPassword')].message")
						.value("От 8 до 72 символов, хотя бы одна буква и цифра"));
	}

	@Test
	void changePasswordRejectsPasswordOverBcryptLimit() throws Exception {
		var user = TestUsers.register(userRepository, 1, UserRole.REQUESTER, false);
		String token = "Bearer " + jwtService.issue(user).token();
		// 80 байт UTF-8 при 41 символе
		String body = "{\"currentPassword\":\"a\",\"newPassword\":\"" + "я".repeat(39) + "12\"}";

		mvc.perform(json(post("/api/auth/change-password"), body).header(HttpHeaders.AUTHORIZATION, token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("newPassword"));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
		return builder.contentType(MediaType.APPLICATION_JSON).content(body);
	}
}
