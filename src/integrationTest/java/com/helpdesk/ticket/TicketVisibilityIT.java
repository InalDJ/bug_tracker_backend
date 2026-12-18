package com.helpdesk.ticket;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.ticket.dto.CommentDto;
import com.helpdesk.ticket.dto.TicketEventDto;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import org.junit.jupiter.api.Test;

class TicketVisibilityIT extends TicketTestBase {

	@Test
	void listAndCardByRole() {
		User other = user("other", UserRole.REQUESTER);
		Long own = createTicket(requester).id();
		Long assigned = createTicket(other).id();
		Long grouped = createTicket(other).id();
		Long created = createTicket(executor).id();
		Long foreign = createTicket(other).id();
		Long groupId = group("Сеть");
		addToGroup(executor, groupId);
		ticket(assign(operator, assigned, executor.getId(), null));
		ticket(assign(operator, grouped, null, groupId));

		assertThat(listIds(requester, "/api/tickets")).containsExactly(own);
		assertThat(listIds(executor, "/api/tickets")).containsExactlyInAnyOrder(assigned, grouped, created);
		assertThat(listIds(operator, "/api/tickets")).containsExactlyInAnyOrder(own, assigned, grouped, created, foreign);
		assertThat(listIds(admin, "/api/tickets")).hasSize(5);

		get(requester, "/api/tickets/" + own).expectStatus().isOk();
		get(requester, "/api/tickets/" + assigned).expectStatus().isForbidden()
				.expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");
		get(executor, "/api/tickets/" + assigned).expectStatus().isOk();
		get(executor, "/api/tickets/" + grouped).expectStatus().isOk();
		get(executor, "/api/tickets/" + created).expectStatus().isOk();
		get(executor, "/api/tickets/" + own).expectStatus().isForbidden();
		get(operator, "/api/tickets/" + foreign).expectStatus().isOk();
		get(admin, "/api/tickets/" + foreign).expectStatus().isOk();

		User analyst = user("analyst", UserRole.ANALYST);
		get(analyst, "/api/tickets").expectStatus().isForbidden();
		get(analyst, "/api/tickets/" + own).expectStatus().isForbidden();

		get(operator, "/api/tickets/999").expectStatus().isNotFound()
				.expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
	}

	@Test
	void internalCommentsAreHiddenFromRequester() {
		Long id = createTicket(requester).id();
		addComment(operator, id, "Для своих", true).expectStatus().isCreated();
		addComment(operator, id, "Для всех", false).expectStatus().isCreated();

		assertThat(comments(requester, id)).extracting(CommentDto::body).containsExactly("Для всех");
		assertThat(comments(operator, id)).hasSize(2);
	}

	@Test
	void requesterSeesFilteredEvents() {
		Long id = createTicket(requester).id();
		ticket(assign(operator, id, executor.getId(), group("Сеть")));

		assertThat(events(operator, id)).extracting(TicketEventDto::type)
				.containsExactly(TicketEventType.ROUTING_FAILED, TicketEventType.ASSIGNEE_CHANGED,
						TicketEventType.GROUP_CHANGED);
		assertThat(events(requester, id)).extracting(TicketEventDto::type)
				.containsExactly(TicketEventType.ASSIGNEE_CHANGED);
	}
}
