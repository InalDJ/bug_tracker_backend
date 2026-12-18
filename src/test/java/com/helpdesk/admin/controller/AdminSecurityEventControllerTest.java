package com.helpdesk.admin.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = AdminSecurityEventController.class)
@Import(WebSliceTestConfig.class)
class AdminSecurityEventControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private SecurityEventService securityEventService;

	@MockitoBean
	private UserRepository userRepository;

	@Test
	void invalidDate() throws Exception {
		mvc.perform(admin(get("/api/admin/security-events?from=2026-13-01")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
				.andExpect(jsonPath("$.detail").value("Неверное значение параметра from."));
	}

	@Test
	void parametersReachService() throws Exception {
		PageRequest expected = PageRequest.of(1, 5,
				Sort.by("createdAt").descending().and(Sort.by("id").descending()));
		when(securityEventService.search(any(), any(), any(), any(), any()))
				.thenReturn(new PageImpl<>(List.of(), expected, 0));

		mvc.perform(admin(get("/api/admin/security-events"
						+ "?type=LOGIN_FAILURE&from=2026-03-01&to=2026-03-02&q=adm&page=1&size=5")))
				.andExpect(status().isOk());

		verify(securityEventService).search(eq(SecurityEventType.LOGIN_FAILURE), eq(LocalDate.of(2026, 3, 1)),
				eq(LocalDate.of(2026, 3, 2)), eq("adm"), eq(expected));
	}

	private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder builder) {
		var user = TestUsers.register(userRepository, 1, UserRole.ADMIN, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
