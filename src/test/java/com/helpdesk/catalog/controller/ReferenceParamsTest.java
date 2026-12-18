package com.helpdesk.catalog.controller;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.admin.controller.AdminCalendarController;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.sla.service.CalendarService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.controller.UserController;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import com.helpdesk.user.service.UserLookupService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = {UserController.class, AdminCalendarController.class})
@Import(WebSliceTestConfig.class)
class ReferenceParamsTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private UserLookupService userLookupService;

	@MockitoBean
	private CalendarService calendarService;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	@Test
	void unknownRole() throws Exception {
		mvc.perform(as(UserRole.OPERATOR, get("/api/users?role=BOSS")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
				.andExpect(jsonPath("$.detail").value("Неверное значение параметра role."));
	}

	@Test
	void invalidActive() throws Exception {
		mvc.perform(as(UserRole.OPERATOR, get("/api/users?active=yes")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
	}

	@Test
	void userFiltersReachService() throws Exception {
		mvc.perform(as(UserRole.OPERATOR, get("/api/users?role=EXECUTOR&role=OPERATOR&active=true&groupId=3")))
				.andExpect(status().isOk());

		verify(userLookupService).lookup(List.of(UserRole.EXECUTOR, UserRole.OPERATOR), true, 3L);
	}

	@Test
	void invalidYear() throws Exception {
		mvc.perform(as(UserRole.ADMIN, get("/api/admin/calendar/exceptions?year=26")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Неверное значение параметра year."));
	}

	private MockHttpServletRequestBuilder as(UserRole role, MockHttpServletRequestBuilder builder) {
		var user = TestUsers.register(userRepository, 1, role, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
