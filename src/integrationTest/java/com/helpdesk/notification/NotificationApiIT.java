package com.helpdesk.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.common.web.PageResponse;
import com.helpdesk.notification.dto.NotificationDto;
import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.client.RestTestClient;

class NotificationApiIT extends TicketTestBase {

	private static final Instant NOW = Instant.parse("2030-06-03T07:00:00Z");

	private TicketDto ticket;
	private Long older;
	private Long digest;
	private Long foreign;

	@BeforeEach
	void prepare() {
		mutableClock.set(NOW);
		ticket = createTicket(requester);
		awaitNotifications();
		jdbc.update("DELETE FROM notification");
		older = insert(requester, ticket.id(), "SLA_WARNING", NOW.minusSeconds(60));
		digest = insert(requester, null, "SLA_DIGEST_OPERATOR", NOW);
		foreign = insert(operator, ticket.id(), "SLA_WARNING", NOW);
	}

	@Test
	void listsOwnNewestFirst() {
		List<NotificationDto> list = list("/api/notifications");

		assertThat(list).extracting(NotificationDto::id).containsExactly(digest, older);
		assertThat(list.get(0).ticketId()).isNull();
		assertThat(list.get(0).ticketNumber()).isNull();
		assertThat(list.get(1).ticketNumber()).isEqualTo(ticket.number());
	}

	@Test
	void readingChangesUnreadOnce() {
		unreadCount(2);
		read(older).expectStatus().isNoContent();
		OffsetDateTime first = readAt(older);
		assertThat(first).isNotNull();

		mutableClock.advance(Duration.ofMinutes(1));
		read(older).expectStatus().isNoContent();
		assertThat(readAt(older)).isEqualTo(first);
		assertThat(list("/api/notifications?unreadOnly=true")).extracting(NotificationDto::id).containsExactly(digest);
		unreadCount(1);

		post("/api/notifications/read-all").expectStatus().isNoContent();
		unreadCount(0);
		assertThat(readAt(foreign)).isNull();
	}

	@Test
	void foreignAndMissingAreNotFound() {
		read(foreign).expectStatus().isNotFound();
		read(foreign + 1000).expectStatus().isNotFound();
		assertThat(readAt(foreign)).isNull();
	}

	@Test
	void parametersAndAccess() {
		get(requester, "/api/notifications?unreadOnly=yes").expectStatus().isBadRequest();
		get(user("analyst", UserRole.ANALYST), "/api/notifications").expectStatus().isForbidden();
	}

	private Long insert(User user, Long ticketId, String type, Instant createdAt) {
		return jdbc.queryForObject("INSERT INTO notification(user_id, ticket_id, type, title, body, created_at)"
				+ " VALUES (?, ?, ?, 'Тема', 'Текст', ?) RETURNING id", Long.class, user.getId(), ticketId, type,
				OffsetDateTime.ofInstant(createdAt, ZoneOffset.UTC));
	}

	private List<NotificationDto> list(String uri) {
		return get(requester, uri).expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<PageResponse<NotificationDto>>() {
				}).returnResult().getResponseBody().content();
	}

	private void unreadCount(int expected) {
		get(requester, "/api/notifications/unread-count").expectStatus().isOk()
				.expectBody().jsonPath("$.count").isEqualTo(expected);
	}

	private RestTestClient.ResponseSpec read(Long id) {
		return post("/api/notifications/" + id + "/read");
	}

	private RestTestClient.ResponseSpec post(String uri) {
		return client.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(requester)).exchange();
	}

	private OffsetDateTime readAt(Long id) {
		return jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", OffsetDateTime.class, id);
	}
}
