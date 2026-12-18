package com.helpdesk.notification.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.notification.service.InAppNotificationService;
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

@WebMvcTest(controllers = NotificationController.class)
@Import(WebSliceTestConfig.class)
class NotificationControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private InAppNotificationService service;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	@Test
	void unreadOnlyIsStrict() throws Exception {
		mvc.perform(authorized(get("/api/notifications?unreadOnly=yes")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
	}

	@Test
	void sizeIsValidated() throws Exception {
		mvc.perform(authorized(get("/api/notifications?size=0")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("size"));
	}

	@Test
	void readReturnsNoContent() throws Exception {
		mvc.perform(authorized(post("/api/notifications/5/read"))).andExpect(status().isNoContent());

		verify(service).read(any(), eq(5L));
	}

	private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder) {
		var user = TestUsers.register(userRepository, 1, UserRole.REQUESTER, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
