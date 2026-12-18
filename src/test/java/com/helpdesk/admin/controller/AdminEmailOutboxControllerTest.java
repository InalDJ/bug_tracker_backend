package com.helpdesk.admin.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.notification.service.EmailOutboxAdminService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = AdminEmailOutboxController.class)
@Import(WebSliceTestConfig.class)
class AdminEmailOutboxControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private EmailOutboxAdminService service;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	@Test
	void unknownStatusIsMalformed() throws Exception {
		mvc.perform(authorized(get("/api/admin/email-outbox?status=FOO"), UserRole.ADMIN))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
				.andExpect(jsonPath("$.detail").value("Неверное значение параметра status."));
	}

	@Test
	void retryReturnsNoContent() throws Exception {
		mvc.perform(authorized(post("/api/admin/email-outbox/7/retry"), UserRole.ADMIN))
				.andExpect(status().isNoContent());

		verify(service).retry(any(), eq(7L));
	}

	@Test
	void operatorIsForbidden() throws Exception {
		mvc.perform(authorized(get("/api/admin/email-outbox"), UserRole.OPERATOR))
				.andExpect(status().isForbidden());
	}

	private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder, UserRole role) {
		var user = TestUsers.register(userRepository, role.ordinal() + 1, role, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
