package com.helpdesk.admin.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.notification.dto.NotificationTemplateDto;
import com.helpdesk.notification.dto.TemplatePreviewResponse;
import com.helpdesk.notification.entity.NotificationType;
import com.helpdesk.notification.service.NotificationTemplateService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = AdminNotificationTemplateController.class)
@Import(WebSliceTestConfig.class)
class AdminNotificationTemplateControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private NotificationTemplateService service;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	@Test
	void listReturnsTemplates() throws Exception {
		when(service.list()).thenReturn(List.of(new NotificationTemplateDto(NotificationType.SLA_WARNING, "Имя",
				"Тема", "Текст", true, NotificationType.SLA_WARNING.variables(), Instant.EPOCH)));

		mvc.perform(authorized(get("/api/admin/notification-templates"), UserRole.ADMIN))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].code").value("SLA_WARNING"))
				.andExpect(jsonPath("$[0].enabled").value(true));
	}

	@Test
	void previewReturnsRenderedText() throws Exception {
		when(service.preview(eq("SLA_WARNING"), any())).thenReturn(new TemplatePreviewResponse("Тема", "Текст"));

		mvc.perform(authorized(post("/api/admin/notification-templates/SLA_WARNING/preview"), UserRole.ADMIN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"subject\":\"a\",\"body\":\"b\",\"enabled\":true}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.subject").value("Тема"));
	}

	@Test
	void operatorIsForbidden() throws Exception {
		mvc.perform(authorized(get("/api/admin/notification-templates"), UserRole.OPERATOR))
				.andExpect(status().isForbidden());
	}

	private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder, UserRole role) {
		var user = TestUsers.register(userRepository, role.ordinal() + 1, role, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
