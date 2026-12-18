package com.helpdesk.admin.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.dto.UserCreatedResponse;
import com.helpdesk.user.dto.UserDto;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import com.helpdesk.user.service.UserAdminService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = AdminUserController.class)
@Import(WebSliceTestConfig.class)
class AdminUserControllerTest {

	private static final String VALID_CREATE = "{\"username\":\"petrov\",\"fullName\":\"Петров\","
			+ "\"email\":\"petrov@helpdesk.local\",\"role\":\"REQUESTER\",\"groupIds\":[]}";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private UserAdminService userAdminService;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	@Test
	void createValidatesEveryField() throws Exception {
		String body = "{\"username\":\"a\",\"fullName\":\" \",\"email\":\"bad\",\"password\":\"short\"}";

		mvc.perform(json(post("/api/admin/users"), body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors.length()").value(6))
				.andExpect(jsonPath("$.errors[?(@.field=='username')].message")
						.value("Логин: 3-100 символов: латиница, цифры, . _ -"))
				.andExpect(jsonPath("$.errors[?(@.field=='fullName')].message").value("ФИО: от 1 до 255 символов"))
				.andExpect(jsonPath("$.errors[?(@.field=='email')].message").value("Укажите корректный e-mail"))
				.andExpect(jsonPath("$.errors[?(@.field=='role')].message").value("Неизвестная роль"))
				.andExpect(jsonPath("$.errors[?(@.field=='password')].message")
						.value("От 8 до 72 символов, хотя бы одна буква и цифра"))
				.andExpect(jsonPath("$.errors[?(@.field=='groupIds')].message").value("Группа не найдена"));
	}

	@Test
	void createRejectsPasswordOverBcryptLimit() throws Exception {
		// 80 байт UTF-8 при 41 символе
		String body = VALID_CREATE.replace("}", ",\"password\":\"" + "я".repeat(39) + "12\"}");

		mvc.perform(json(post("/api/admin/users"), body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("password"));
	}

	@Test
	void updateValidatesEveryField() throws Exception {
		mvc.perform(json(put("/api/admin/users/2"), "{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.length()").value(5))
				.andExpect(jsonPath("$.errors[?(@.field=='fullName')].message").value("ФИО: от 1 до 255 символов"))
				.andExpect(jsonPath("$.errors[?(@.field=='email')].message").value("Укажите корректный e-mail"))
				.andExpect(jsonPath("$.errors[?(@.field=='role')].message").value("Неизвестная роль"))
				.andExpect(jsonPath("$.errors[?(@.field=='groupIds')].message").value("Группа не найдена"))
				.andExpect(jsonPath("$.errors[?(@.field=='active')].message").value("Укажите статус"));
	}

	@Test
	void createReturnsLocation() throws Exception {
		UserDto user = new UserDto(15L, "petrov", "Петров", "petrov@helpdesk.local", UserRole.REQUESTER, true, true,
				Instant.EPOCH, null, List.of());
		when(userAdminService.create(any(), any())).thenReturn(new UserCreatedResponse(user, "Temp2026abcd"));

		mvc.perform(json(post("/api/admin/users"), VALID_CREATE))
				.andExpect(status().isCreated())
				.andExpect(header().string(HttpHeaders.LOCATION, "/api/admin/users/15"))
				.andExpect(jsonPath("$.temporaryPassword").value("Temp2026abcd"));
	}

	@ParameterizedTest
	@CsvSource({
			"size=0, VALIDATION_FAILED",
			"page=-1, MALFORMED_REQUEST",
			"role=FOO, MALFORMED_REQUEST",
			"active=yes, MALFORMED_REQUEST"})
	void invalidListParameters(String query, String code) throws Exception {
		String name = query.substring(0, query.indexOf('='));
		var result = mvc.perform(authorized(get("/api/admin/users?" + query), UserRole.ADMIN))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(code));
		if (code.equals("VALIDATION_FAILED")) {
			result.andExpect(jsonPath("$.errors[0].field").value(name));
		} else {
			result.andExpect(jsonPath("$.detail").value("Неверное значение параметра " + name + "."));
		}
	}

	@Test
	void operatorIsForbidden() throws Exception {
		mvc.perform(authorized(get("/api/admin/users"), UserRole.OPERATOR))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void listPassesSort() throws Exception {
		PageRequest expected = PageRequest.of(0, 20,
				Sort.by("fullName").ascending().and(Sort.by("id").ascending()));
		when(userAdminService.list(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of(), expected, 0));

		mvc.perform(authorized(get("/api/admin/users"), UserRole.ADMIN)).andExpect(status().isOk());

		verify(userAdminService).list(isNull(), isNull(), isNull(), eq(expected));
	}

	private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
		return authorized(builder, UserRole.ADMIN).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder, UserRole role) {
		var user = TestUsers.register(userRepository, role.ordinal() + 1, role, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
