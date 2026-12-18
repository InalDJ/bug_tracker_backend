package com.helpdesk.ticket;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.ticket.dto.ChangeStatusRequest;
import com.helpdesk.ticket.dto.CommentDto;
import com.helpdesk.ticket.dto.RatingRequest;
import com.helpdesk.ticket.dto.StatusHistoryDto;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.dto.TicketEventDto;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.entity.TicketStatus;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

class TicketLifecycleIT extends TicketTestBase {

	@Value("${app.timezone}")
	private ZoneId zone;

	@Test
	void fullLifecycle() {
		Long id = createTicket(requester).id();

		ticket(assign(operator, id, executor.getId(), null));
		assertThat(moved(executor, id, TicketStatus.IN_PROGRESS, null, null).status())
				.isEqualTo(TicketStatus.IN_PROGRESS);
		moved(executor, id, TicketStatus.AWAITING_REQUESTER, "Уточните версию", null);
		addComment(requester, id, "Версия 2026", false).expectStatus().isCreated();
		assertThat(load(requester, id).status()).isEqualTo(TicketStatus.IN_PROGRESS);
		moved(executor, id, TicketStatus.RESOLVED, null, "Переустановлено");
		moved(requester, id, TicketStatus.IN_PROGRESS, "Не помогло", null);
		moved(executor, id, TicketStatus.RESOLVED, null, "Обновлен драйвер");
		TicketDto closed = moved(requester, id, TicketStatus.CLOSED, null, null);
		assertThat(closed.closedAt()).isNotNull();

		String rating = "/api/tickets/" + id + "/rating";
		post(requester, rating, new RatingRequest(5, "Спасибо", null)).expectStatus().isOk()
				.expectBody().jsonPath("$.rating.score").isEqualTo(5);
		post(requester, rating, new RatingRequest(4, null, null)).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("ALREADY_RATED");

		List<StatusHistoryDto> history = history(requester, id);
		assertThat(history).hasSize(7);
		assertThat(history).extracting(StatusHistoryDto::toStatus).containsExactly(
				TicketStatus.IN_PROGRESS, TicketStatus.AWAITING_REQUESTER, TicketStatus.IN_PROGRESS,
				TicketStatus.RESOLVED, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, TicketStatus.CLOSED);
		assertThat(history.get(2).fromStatus()).isEqualTo(TicketStatus.AWAITING_REQUESTER);
		assertThat(history.get(2).commentId()).isNull();
		assertThat(history.get(1).comment()).isEqualTo("Уточните версию");
		assertThat(events(requester, id)).extracting(TicketEventDto::type).containsExactly(TicketEventType.ASSIGNEE_CHANGED);
		assertThat(events(operator, id)).extracting(TicketEventDto::type)
				.containsExactly(TicketEventType.ROUTING_FAILED, TicketEventType.ASSIGNEE_CHANGED,
						TicketEventType.RATED);
		assertThat(comments(requester, id)).extracting(CommentDto::body)
				.containsExactly("Уточните версию", "Версия 2026", "Не помогло");
	}

	@Test
	void operatorClosesAwaitingTicketInThreeTransitions() {
		Long id = createTicket(requester).id();
		moved(operator, id, TicketStatus.IN_PROGRESS, null, null);
		moved(operator, id, TicketStatus.AWAITING_REQUESTER, "Уточните", null);

		moved(operator, id, TicketStatus.IN_PROGRESS, null, null);
		moved(operator, id, TicketStatus.RESOLVED, null, "Готово");

		assertThat(moved(operator, id, TicketStatus.CLOSED, null, null).status()).isEqualTo(TicketStatus.CLOSED);
	}

	@Test
	void staleVersionAndRequiredFields() {
		TicketDto created = createTicket(requester);
		Long id = created.id();
		moved(operator, id, TicketStatus.IN_PROGRESS, null, null);

		patch(operator, "/api/tickets/" + id + "/status",
				new ChangeStatusRequest(TicketStatus.RESOLVED, null, "Готово", created.version()))
				.expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("VERSION_CONFLICT");
		changeStatus(operator, id, TicketStatus.RESOLVED, null, " ")
				.expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.code").isEqualTo("RESOLUTION_REQUIRED");
		changeStatus(operator, id, TicketStatus.AWAITING_REQUESTER, null, null)
				.expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.code").isEqualTo("COMMENT_REQUIRED");
	}

	@Test
	void numbersAreSequentialWithinDay() {
		TicketDto first = createTicket(requester);
		TicketDto second = createTicket(requester);

		String day = DateTimeFormatter.BASIC_ISO_DATE.format(first.createdAt().atZone(zone).toLocalDate());
		assertThat(first.number()).isEqualTo(day + "-0001");
		assertThat(second.number()).isEqualTo(day + "-0002");
	}
}
