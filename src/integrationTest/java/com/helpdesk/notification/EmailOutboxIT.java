package com.helpdesk.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.notification.service.EmailOutboxSender;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.client.RestTestClient;

class EmailOutboxIT extends IntegrationTestBase {

	private static final Instant NOW = Instant.parse("2030-06-03T07:00:00Z");

	@Autowired
	private EmailOutboxSender sender;

	private GreenMail greenMail;
	private User admin;
	private Long id;

	@BeforeEach
	void prepare() {
		mutableClock.set(NOW);
		admin = createUser("boss", UserRole.ADMIN, "Secret2026", false);
		id = jdbc.queryForObject("INSERT INTO email_outbox(recipient_user_id, recipient_email, subject, body,"
				+ " status, attempts, next_attempt_at, created_at)"
				+ " VALUES (?, ?, 'Заявка решена', 'Проверьте решение.', 'PENDING', 0, ?, ?) RETURNING id",
				Long.class, admin.getId(), admin.getEmail(), OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC),
				OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
	}

	@AfterEach
	void stopSmtp() {
		if (greenMail != null) {
			greenMail.stop();
		}
	}

	@Test
	void retriesUntilSmtpIsBack() throws Exception {
		sender.sendDue();
		assertThat(row()).containsEntry("status", "PENDING").containsEntry("attempts", 1);
		assertThat(row().get("last_error")).isNotNull();

		mutableClock.advance(Duration.ofMinutes(2));
		sender.sendDue();
		assertThat(row()).containsEntry("attempts", 2);

		greenMail = new GreenMail(ServerSetupTest.SMTP);
		greenMail.start();
		mutableClock.advance(Duration.ofMinutes(4));
		sender.sendDue();

		assertThat(row()).containsEntry("status", "SENT").containsEntry("attempts", 3);
		assertThat(row().get("sent_at")).isNotNull();
		assertThat(greenMail.waitForIncomingEmail(5000, 1)).isTrue();
		assertThat(greenMail.getReceivedMessages()[0].getSubject()).isEqualTo("Заявка решена");
		assertThat(greenMail.getReceivedMessages()[0].getContent().toString()).contains("Проверьте решение.");
	}

	@Test
	void failsAfterTenAttemptsAndCanBeRetried() {
		for (int i = 0; i < 10; i++) {
			sender.sendDue();
			mutableClock.advance(Duration.ofMinutes(60));
		}
		assertThat(row()).containsEntry("status", "FAILED").containsEntry("attempts", 10);

		get(admin, "/api/admin/email-outbox?status=FAILED").expectStatus().isOk()
				.expectBody().jsonPath("$.totalElements").isEqualTo(1);
		retry(admin, id).expectStatus().isNoContent();
		assertThat(row()).containsEntry("status", "PENDING").containsEntry("attempts", 0);
		assertThat(row().get("last_error")).isNotNull();

		retry(admin, id).expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.code").isEqualTo("EMAIL_NOT_FAILED");
		retry(admin, id + 1000).expectStatus().isNotFound();
	}

	@Test
	void listParametersAndAccess() {
		get(admin, "/api/admin/email-outbox?status=SENT").expectStatus().isOk()
				.expectBody().jsonPath("$.totalElements").isEqualTo(0);
		get(admin, "/api/admin/email-outbox?status=FOO").expectStatus().isBadRequest();
		User operator = createUser("operator", UserRole.OPERATOR, "Secret2026", false);
		get(operator, "/api/admin/email-outbox").expectStatus().isForbidden();
	}

	private Map<String, Object> row() {
		return jdbc.queryForMap("SELECT status, attempts, last_error, sent_at FROM email_outbox WHERE id = ?", id);
	}

	private RestTestClient.ResponseSpec get(User actor, String uri) {
		return client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(actor)).exchange();
	}

	private RestTestClient.ResponseSpec retry(User actor, long emailId) {
		return client.post().uri("/api/admin/email-outbox/" + emailId + "/retry")
				.header(HttpHeaders.AUTHORIZATION, bearer(actor)).exchange();
	}
}
