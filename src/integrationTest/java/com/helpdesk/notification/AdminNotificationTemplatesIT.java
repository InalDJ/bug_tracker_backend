package com.helpdesk.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.notification.dto.NotificationTemplateDto;
import com.helpdesk.notification.dto.TemplatePreviewResponse;
import com.helpdesk.notification.dto.TemplateUpdateRequest;
import com.helpdesk.notification.entity.NotificationType;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

class AdminNotificationTemplatesIT extends IntegrationTestBase {

	private static final String BASE = "/api/admin/notification-templates";
	private static final String CODE = "TICKET_RESOLVED_REQUESTER";
	private static final Instant NOW = Instant.parse("2030-06-03T07:00:00Z");

	private User admin;

	@BeforeEach
	void prepare() {
		mutableClock.set(NOW);
		admin = createUser("boss", UserRole.ADMIN, "Secret2026", false);
	}

	@Test
	void listsAllInOrder() {
		List<NotificationTemplateDto> templates = list();

		assertThat(templates).extracting(NotificationTemplateDto::code).containsExactly(NotificationType.values());
		assertThat(templates).allSatisfy(t -> assertThat(t.variables()).isEqualTo(t.code().variables()));
	}

	@Test
	void updateSavesCyrillicAndRecordsEvent() {
		NotificationTemplateDto updated = put(CODE, new TemplateUpdateRequest("Решено: {{title}}", "{{resolution}}",
				false)).expectStatus().isOk().expectBody(NotificationTemplateDto.class).returnResult()
				.getResponseBody();

		assertThat(updated.updatedAt()).isEqualTo(NOW);
		assertThat(list()).filteredOn(t -> t.code().name().equals(CODE)).singleElement().satisfies(t -> {
			assertThat(t.subject()).isEqualTo("Решено: {{title}}");
			assertThat(t.enabled()).isFalse();
		});
		assertThat(securityEvents("SETTINGS_CHANGED")).isEqualTo(1);
	}

	@Test
	void invalidRequests() {
		put(CODE, new TemplateUpdateRequest("{{a}}", "{{b}}", true)).expectStatus().isEqualTo(422)
				.expectBody()
				.jsonPath("$.code").isEqualTo("UNKNOWN_TEMPLATE_VARIABLE")
				.jsonPath("$.errors[0].field").isEqualTo("subject")
				.jsonPath("$.errors[1].field").isEqualTo("body");
		put(CODE, new TemplateUpdateRequest(" ", "", null)).expectStatus().isBadRequest()
				.expectBody()
				.jsonPath("$.errors[0].field").isEqualTo("subject")
				.jsonPath("$.errors[1].field").isEqualTo("body")
				.jsonPath("$.errors[2].field").isEqualTo("enabled");
		put("NOPE", new TemplateUpdateRequest("a", "b", true)).expectStatus().isNotFound();
		assertThat(securityEvents("SETTINGS_CHANGED")).isZero();
	}

	@Test
	void previewRendersSample() {
		TemplatePreviewResponse preview = client.post().uri(BASE + "/" + CODE + "/preview")
				.header(HttpHeaders.AUTHORIZATION, bearer(admin))
				.contentType(MediaType.APPLICATION_JSON)
				.body(new TemplateUpdateRequest("{{ticketNumber}}", "{{resolution}}", true))
				.exchange().expectStatus().isOk()
				.expectBody(TemplatePreviewResponse.class).returnResult().getResponseBody();

		assertThat(preview.subject()).isEqualTo("20260610-0042");
		assertThat(preview.body()).isEqualTo("Заменен картридж, печать проверена.");
	}

	@Test
	void onlyAdmin() {
		User operator = createUser("operator", UserRole.OPERATOR, "Secret2026", false);

		client.get().uri(BASE).header(HttpHeaders.AUTHORIZATION, bearer(operator)).exchange()
				.expectStatus().isForbidden();
	}

	private List<NotificationTemplateDto> list() {
		return Arrays.asList(client.get().uri(BASE).header(HttpHeaders.AUTHORIZATION, bearer(admin)).exchange()
				.expectStatus().isOk().expectBody(NotificationTemplateDto[].class).returnResult().getResponseBody());
	}

	private RestTestClient.ResponseSpec put(String code, TemplateUpdateRequest request) {
		return client.put().uri(BASE + "/" + code)
				.header(HttpHeaders.AUTHORIZATION, bearer(admin))
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.exchange();
	}
}
