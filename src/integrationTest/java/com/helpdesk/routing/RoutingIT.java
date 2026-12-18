package com.helpdesk.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.ticket.dto.ClassificationRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.util.List;
import org.junit.jupiter.api.Test;

class RoutingIT extends TicketTestBase {

	/** «Прочие обращения» из V11. */
	private static final long OTHER_CATEGORY_ID = 5L;

	@Test
	void ticketsAreDistributedByLoad() {
		Long groupId = linkedGroup(executor);
		User second = user("second", UserRole.EXECUTOR);
		addToGroup(second, groupId);

		TicketDto first = createTicket(requester);

		assertThat(first.assignee().id()).isEqualTo(executor.getId());
		assertThat(first.group().name()).isEqualTo("Сеть");
		assertThat(eventTypes(first.id())).containsExactly("AUTO_ASSIGNED");
		assertThat(jdbc.queryForObject("SELECT new_value FROM ticket_event WHERE ticket_id = ? "
				+ "AND type = 'AUTO_ASSIGNED' AND actor_id IS NULL", String.class, first.id()))
				.isEqualTo("executor (Сеть)");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND last_assigned_at IS NOT NULL",
				Integer.class, executor.getId())).isEqualTo(1);
		assertThat(createTicket(requester).assignee().id()).isEqualTo(second.getId());
	}

	@Test
	void equalLoadPrefersEarlierAssignment() {
		Long groupId = linkedGroup(executor);
		User second = user("second", UserRole.EXECUTOR);
		addToGroup(second, groupId);
		jdbc.update("UPDATE users SET last_assigned_at = now() WHERE id = ?", executor.getId());

		assertThat(createTicket(requester).assignee().id()).isEqualTo(second.getId());
	}

	@Test
	void subcategoryUsesParentGroups() {
		linkedGroup(executor);
		Long subcategoryId = jdbc.queryForObject(
				"INSERT INTO category(name, parent_id) VALUES ('Подкатегория', ?) RETURNING id", Long.class,
				CATEGORY_ID);

		TicketDto created = createTicket(requester, "Нет сети", "Пропало соединение", subcategoryId, null);

		assertThat(created.assignee().id()).isEqualTo(executor.getId());
	}

	@Test
	void ticketWithoutCategoryIsNotRouted() {
		linkedGroup(executor);

		TicketDto created = createTicket(requester, "Нет сети", "Пропало соединение", null, null);

		assertThat(created.assignee()).isNull();
		assertThat(eventTypes(created.id())).containsExactly("ROUTING_FAILED");
		assertThat(failureReason(created.id())).isEqualTo("Не указана категория");
	}

	@Test
	void onlyActiveExecutorsAreCandidates() {
		Long groupId = linkedGroup(executor);
		addToGroup(operator, groupId);
		User second = user("second", UserRole.EXECUTOR);
		addToGroup(second, groupId);
		deactivate(executor);

		assertThat(createTicket(requester).assignee().id()).isEqualTo(second.getId());

		deactivate(second);
		TicketDto unassigned = createTicket(requester);

		assertThat(unassigned.assignee()).isNull();
		assertThat(failureReason(unassigned.id())).isEqualTo("Нет доступных исполнителей");
	}

	@Test
	void thresholdCountsOnlyActiveTickets() {
		linkedGroup(executor);
		setMaxAssignments(1);

		TicketDto first = createTicket(requester);
		assertThat(first.assignee().id()).isEqualTo(executor.getId());
		assertThat(createTicket(requester).assignee()).isNull();

		jdbc.update("UPDATE ticket SET status = 'AWAITING_REQUESTER' WHERE id = ?", first.id());

		assertThat(createTicket(requester).assignee().id()).isEqualTo(executor.getId());
	}

	@Test
	void classificationRoutesUnassignedNewTicket() {
		Long id = createTicket(requester, "Нет сети", "Пропало соединение", null, null).id();
		linkedGroup(executor);

		TicketDto classified = classify(id, CATEGORY_ID);

		assertThat(classified.assignee().id()).isEqualTo(executor.getId());
		assertThat(eventTypes(id)).containsExactly("ROUTING_FAILED", "CATEGORY_CHANGED", "AUTO_ASSIGNED");
	}

	@Test
	void classificationDoesNotRouteAssignedOrStartedTicket() {
		linkedGroup(executor);
		Long assigned = createTicket(requester).id();
		Long started = createTicket(requester, "Нет сети", "Пропало соединение", null, null).id();
		moved(operator, started, TicketStatus.IN_PROGRESS, null, null);

		classify(assigned, OTHER_CATEGORY_ID);
		classify(started, CATEGORY_ID);

		assertThat(eventTypes(assigned)).containsExactly("AUTO_ASSIGNED", "CATEGORY_CHANGED");
		assertThat(eventTypes(started)).containsExactly("ROUTING_FAILED", "ASSIGNEE_CHANGED", "CATEGORY_CHANGED");
	}

	/** Группа «Сеть» с участником, связанная с первой категорией. */
	private Long linkedGroup(User member) {
		Long groupId = group("Сеть");
		addToGroup(member, groupId);
		linkCategory(CATEGORY_ID, groupId);
		return groupId;
	}

	private void deactivate(User user) {
		jdbc.update("UPDATE users SET is_active = false WHERE id = ?", user.getId());
	}

	private TicketDto classify(Long id, Long categoryId) {
		return ticket(patch(operator, "/api/tickets/" + id + "/classification",
				new ClassificationRequest(categoryId, null, null, null, null)));
	}

	private List<String> eventTypes(Long ticketId) {
		return jdbc.queryForList("SELECT type FROM ticket_event WHERE ticket_id = ? ORDER BY id", String.class,
				ticketId);
	}

	private String failureReason(Long ticketId) {
		return jdbc.queryForObject(
				"SELECT new_value FROM ticket_event WHERE ticket_id = ? AND type = 'ROUTING_FAILED'", String.class,
				ticketId);
	}
}
