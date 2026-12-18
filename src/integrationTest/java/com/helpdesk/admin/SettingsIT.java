package com.helpdesk.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.admin.dto.PriorityMatrixDto;
import com.helpdesk.admin.dto.PriorityMatrixEntry;
import com.helpdesk.admin.dto.SettingsDto;
import com.helpdesk.ticket.entity.ImpactLevel;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.user.entity.UserRole;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

class SettingsIT extends IntegrationTestBase {

	private static final String PASSWORD = "Secret2026";
	private static final String SETTINGS = "/api/admin/settings";
	private static final String MATRIX = "/api/admin/priority-matrix";

	private String adminToken;

	@BeforeEach
	void createAdmin() {
		adminToken = bearer(createUser("boss", UserRole.ADMIN, PASSWORD, false));
	}

	@Test
	void settings() {
		get(SETTINGS, adminToken).expectStatus().isOk()
				.expectBody()
				.jsonPath("$.slaWarningThresholdPercent").isEqualTo(80)
				.jsonPath("$.slaDefaultResponseMinutes").isEqualTo(1440)
				.jsonPath("$.slaDefaultResolutionMinutes").isEqualTo(2400)
				.jsonPath("$.priorityFactors.HIGH").isEqualTo(1.0)
				.jsonPath("$.autoCloseWorkingDays").isEqualTo(3)
				.jsonPath("$.maxAssignmentsPerExecutor").isEqualTo(10)
				.jsonPath("$.timezone").isEqualTo("Europe/Moscow");

		put(SETTINGS, settingsWith("1.5")).expectStatus().isOk();

		get(SETTINGS, adminToken).expectStatus().isOk()
				.expectBody()
				.jsonPath("$.slaWarningThresholdPercent").isEqualTo(70)
				.jsonPath("$.priorityFactors.HIGH").isEqualTo(1.5)
				.jsonPath("$.maxAssignmentsPerExecutor").isEqualTo(25);
		assertThat(securityEvents("SETTINGS_CHANGED")).isEqualTo(1);
	}

	@Test
	void invalidFactor() {
		put(SETTINGS, settingsWith("0.15")).expectStatus().isBadRequest()
				.expectBody().jsonPath("$.errors[0].field").isEqualTo("priorityFactors.HIGH");
		assertThat(securityEvents("SETTINGS_CHANGED")).isZero();
	}

	@Test
	void priorityMatrix() {
		get(MATRIX, adminToken).expectStatus().isOk()
				.expectBody()
				.jsonPath("$.entries.length()").isEqualTo(9)
				.jsonPath("$.entries[0].impact").isEqualTo("HIGH")
				.jsonPath("$.entries[0].urgency").isEqualTo("HIGH")
				.jsonPath("$.entries[0].priority").isEqualTo("CRITICAL");

		List<PriorityMatrixEntry> entries = seededEntries();
		put(MATRIX, new PriorityMatrixDto(entries.subList(0, 8))).expectStatus().isBadRequest()
				.expectBody().jsonPath("$.errors[0].field").isEqualTo("entries");

		entries.set(0, new PriorityMatrixEntry(ImpactLevel.HIGH, ImpactLevel.HIGH, TicketPriority.LOW));
		put(MATRIX, new PriorityMatrixDto(entries)).expectStatus().isOk();
		get(MATRIX, adminToken).expectStatus().isOk()
				.expectBody().jsonPath("$.entries[0].priority").isEqualTo("LOW");
		assertThat(securityEvents("SETTINGS_CHANGED")).isEqualTo(1);
	}

	@Test
	void publicMatrixAccess() {
		get("/api/priority-matrix", bearer(createUser("oper", UserRole.OPERATOR, PASSWORD, false)))
				.expectStatus().isOk();
		get("/api/priority-matrix", bearer(createUser("exec", UserRole.EXECUTOR, PASSWORD, false)))
				.expectStatus().isForbidden();
	}

	private static SettingsDto settingsWith(String highFactor) {
		return new SettingsDto(70, 1440, 2400,
				Map.of("LOW", BigDecimal.ONE, "MEDIUM", BigDecimal.ONE, "HIGH", new BigDecimal(highFactor),
						"CRITICAL", BigDecimal.ONE),
				3, 25, null);
	}

	private static List<PriorityMatrixEntry> seededEntries() {
		List<PriorityMatrixEntry> entries = new ArrayList<>();
		for (ImpactLevel impact : List.of(ImpactLevel.HIGH, ImpactLevel.MEDIUM, ImpactLevel.LOW)) {
			for (ImpactLevel urgency : List.of(ImpactLevel.HIGH, ImpactLevel.MEDIUM, ImpactLevel.LOW)) {
				entries.add(new PriorityMatrixEntry(impact, urgency, TicketPriority.MEDIUM));
			}
		}
		return entries;
	}

	private RestTestClient.ResponseSpec get(String uri, String token) {
		return client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private RestTestClient.ResponseSpec put(String uri, Object body) {
		return client.put().uri(uri)
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.exchange();
	}
}
