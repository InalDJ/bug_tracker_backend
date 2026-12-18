package com.helpdesk.ticket;

import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TicketTransitionsIT extends TicketTestBase {

	@ParameterizedTest
	@CsvSource({
			"REQUESTER, 403",
			"OPERATOR, 200",
			"EXECUTOR, 200",
			"ADMIN, 200",
			"ANALYST, 403"})
	void accept(UserRole role, int expected) {
		changeStatus(actor(role), assignedTicket(), TicketStatus.IN_PROGRESS, null, null)
				.expectStatus().isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource({
			"REQUESTER, 200",
			"OPERATOR, 422",
			"EXECUTOR, 403",
			"ADMIN, 422",
			"ANALYST, 403"})
	void cancelWithoutComment(UserRole role, int expected) {
		changeStatus(actor(role), assignedTicket(), TicketStatus.CANCELLED, null, null)
				.expectStatus().isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource({
			"REQUESTER, 200",
			"OPERATOR, 200",
			"EXECUTOR, 403",
			"ADMIN, 200",
			"ANALYST, 403"})
	void confirm(UserRole role, int expected) {
		Long id = assignedTicket();
		moved(operator, id, TicketStatus.IN_PROGRESS, null, null);
		moved(operator, id, TicketStatus.RESOLVED, null, "Готово");

		changeStatus(actor(role), id, TicketStatus.CLOSED, null, null).expectStatus().isEqualTo(expected);
	}

	@Test
	void newCannotBeClosed() {
		changeStatus(operator, assignedTicket(), TicketStatus.CLOSED, null, null)
				.expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.code").isEqualTo("INVALID_STATUS_TRANSITION");
	}

	/** Новая заявка заявителя, назначенная исполнителю. */
	private Long assignedTicket() {
		Long id = createTicket(requester).id();
		ticket(assign(operator, id, executor.getId(), null));
		return id;
	}

	private User actor(UserRole role) {
		return switch (role) {
			case REQUESTER -> requester;
			case OPERATOR -> operator;
			case EXECUTOR -> executor;
			case ADMIN -> admin;
			case ANALYST -> user("analyst", UserRole.ANALYST);
		};
	}
}
