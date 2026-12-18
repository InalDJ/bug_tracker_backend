package com.helpdesk.ticket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.helpdesk.ticket.dto.ClassificationRequest;
import com.helpdesk.ticket.dto.CommentDto;
import com.helpdesk.ticket.dto.EscalateRequest;
import com.helpdesk.ticket.dto.TicketCreateRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.dto.TicketEventDto;
import com.helpdesk.ticket.entity.ImpactLevel;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.dto.UserUpdateRequest;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

class TicketActionsIT extends TicketTestBase {

	/** «Прочие обращения» из V11: сроки длиннее, чем у первой категории. */
	private static final long SLOW_CATEGORY_ID = 5L;

	@Test
	void assignment() {
		Long id = createTicket(requester).id();
		User inactive = user("inactive", UserRole.EXECUTOR);
		inactive.setActive(false);
		userRepository.save(inactive);

		for (User candidate : List.of(admin, requester, inactive)) {
			assign(operator, id, candidate.getId(), null).expectStatus().isEqualTo(422)
					.expectBody().jsonPath("$.code").isEqualTo("INVALID_ASSIGNEE");
		}
		assign(operator, id, null, 999L).expectStatus().isBadRequest()
				.expectBody().jsonPath("$.errors[0].field").isEqualTo("groupId");

		TicketDto assigned = ticket(assign(operator, id, executor.getId(), group("Сеть")));

		assertThat(assigned.assignee().id()).isEqualTo(executor.getId());
		assertThat(assigned.group().name()).isEqualTo("Сеть");
		assertThat(events(operator, id)).extracting(TicketEventDto::type)
				.containsExactly(TicketEventType.ROUTING_FAILED, TicketEventType.ASSIGNEE_CHANGED,
						TicketEventType.GROUP_CHANGED);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND last_assigned_at IS NOT NULL",
				Integer.class, executor.getId())).isEqualTo(1);
	}

	@Test
	void controlCharactersInTitleAreRejected() {
		post(requester, "/api/tickets", new TicketCreateRequest("Abc\0", "Описание", CATEGORY_ID, null))
				.expectStatus().isBadRequest()
				.expectBody().jsonPath("$.code").isEqualTo("VALIDATION_FAILED");
	}

	@Test
	void childOfInactiveCategoryIsNotSelectable() {
		Long child = jdbc.queryForObject("INSERT INTO category (name, parent_id) VALUES ('Дочерняя', ?) RETURNING id",
				Long.class, CATEGORY_ID);
		jdbc.update("UPDATE category SET is_active = false WHERE id = ?", CATEGORY_ID);

		post(requester, "/api/tickets", new TicketCreateRequest("Тема", "Описание", child, null))
				.expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.code").isEqualTo("CATEGORY_INACTIVE");
	}

	@Test
	void roleChangeUnassignsOpenTickets() {
		Long id = createTicket(requester, "Не открывается AutoCAD", "Ошибка при запуске", null, null).id();
		ticket(assign(admin, id, executor.getId(), null));

		client.put().uri("/api/admin/users/{id}", executor.getId())
				.header(HttpHeaders.AUTHORIZATION, bearer(admin))
				.contentType(MediaType.APPLICATION_JSON)
				.body(new UserUpdateRequest(executor.getFullName(), executor.getEmail(), UserRole.ADMIN, List.of(), true))
				.exchange().expectStatus().isOk();

		assertThat(load(admin, id).assignee()).isNull();
		assertThat(events(admin, id))
				.extracting(TicketEventDto::type, TicketEventDto::oldValue)
				.contains(tuple(TicketEventType.ASSIGNEE_CHANGED, executor.getFullName()));
	}

	@Test
	void classification() {
		TicketDto created = createTicket(requester);
		Long id = created.id();

		classify(id, new ClassificationRequest(CATEGORY_ID, TicketPriority.HIGH, ImpactLevel.HIGH, null, null))
				.expectStatus().isBadRequest()
				.expectBody().jsonPath("$.errors[0].field").isEqualTo("priority");
		jdbc.update("UPDATE category SET is_active = false WHERE id = 2");
		classify(id, new ClassificationRequest(2L, null, null, null, null))
				.expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.code").isEqualTo("CATEGORY_INACTIVE");

		TicketDto classified = ticket(classify(id,
				new ClassificationRequest(SLOW_CATEGORY_ID, null, ImpactLevel.HIGH, ImpactLevel.HIGH, null)));

		assertThat(classified.priority()).isEqualTo(TicketPriority.CRITICAL);
		assertThat(classified.sla().resolutionDueAt()).isAfter(created.sla().resolutionDueAt());
		assertThat(events(operator, id)).extracting(TicketEventDto::type)
				.containsExactly(TicketEventType.ROUTING_FAILED, TicketEventType.CATEGORY_CHANGED,
						TicketEventType.PRIORITY_CHANGED, TicketEventType.ROUTING_FAILED);
	}

	@Test
	void escalation() {
		Long id = createTicket(requester).id();
		String uri = "/api/tickets/" + id + "/escalate";

		post(operator, uri, new EscalateRequest("Срочно", null)).expectStatus().isForbidden();
		TicketDto escalated = ticket(post(admin, uri, new EscalateRequest("Срочно", null)));

		assertThat(escalated.status()).isEqualTo(TicketStatus.NEW);
		assertThat(comments(admin, id)).extracting(CommentDto::internal).containsExactly(true);
		assertThat(events(admin, id)).extracting(TicketEventDto::type)
				.containsExactly(TicketEventType.ROUTING_FAILED, TicketEventType.ESCALATED);
		assertThat(escalated.sla().firstResponseAt()).isNull();

		moved(requester, id, TicketStatus.CANCELLED, null, null);
		post(admin, uri, new EscalateRequest("Еще раз", null)).expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.code").isEqualTo("TICKET_CLOSED");
	}

	@Test
	void operatorCommentIsFirstResponse() {
		Long id = createTicket(requester).id();
		addComment(requester, id, "Дополнение", false).expectStatus().isCreated();
		assertThat(load(operator, id).sla().firstResponseAt()).isNull();

		addComment(operator, id, "Принято", false).expectStatus().isCreated();

		assertThat(load(operator, id).sla().firstResponseAt()).isNotNull();
	}

	private RestTestClient.ResponseSpec classify(Long id, ClassificationRequest request) {
		return patch(operator, "/api/tickets/" + id + "/classification", request);
	}
}
