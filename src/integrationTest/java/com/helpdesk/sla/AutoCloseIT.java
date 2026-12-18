package com.helpdesk.sla;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.ticket.dto.ChangeStatusRequest;
import com.helpdesk.ticket.dto.RatingRequest;
import com.helpdesk.ticket.dto.StatusHistoryDto;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.service.AutoCloseJob;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Время - Europe/Moscow (UTC+3); 2030-05-31 - пятница. */
class AutoCloseIT extends TicketTestBase {

	private static final Instant RESOLVED_AT = Instant.parse("2030-05-31T12:00:00Z");
	private static final Instant AUTO_CLOSE_AT = Instant.parse("2030-06-05T12:00:00Z");

	@Autowired
	private AutoCloseJob job;

	@Test
	void closesAfterThreeWorkingDays() {
		TicketDto resolved = resolvedAt(RESOLVED_AT);
		Long id = resolved.id();
		assertThat(resolved.autoCloseAt()).isEqualTo(AUTO_CLOSE_AT);

		closeAt(AUTO_CLOSE_AT.minusSeconds(1));
		assertThat(load(requester, id).status()).isEqualTo(TicketStatus.RESOLVED);

		closeAt(AUTO_CLOSE_AT);
		TicketDto closed = load(requester, id);
		assertThat(closed.status()).isEqualTo(TicketStatus.CLOSED);
		assertThat(closed.closedAt()).isEqualTo(AUTO_CLOSE_AT);
		assertThat(closed.autoCloseAt()).isNull();
		assertThat(closed.version()).isGreaterThan(resolved.version());
		List<StatusHistoryDto> history = history(requester, id);
		StatusHistoryDto last = history.get(history.size() - 1);
		assertThat(last.fromStatus()).isEqualTo(TicketStatus.RESOLVED);
		assertThat(last.toStatus()).isEqualTo(TicketStatus.CLOSED);
		assertThat(last.changedBy()).isNull();

		post(requester, "/api/tickets/" + id + "/rating", new RatingRequest(5, null, null))
				.expectStatus().isOk();
	}

	@Test
	void resolutionOutsideWorkingTimeStartsFromNextWorkingDay() {
		TicketDto resolved = resolvedAt(Instant.parse("2030-06-01T07:00:00Z"));

		assertThat(resolved.autoCloseAt()).isEqualTo(Instant.parse("2030-06-06T06:00:00Z"));
	}

	@Test
	void reopenWithStaleVersionAfterAutoCloseConflicts() {
		TicketDto resolved = resolvedAt(RESOLVED_AT);
		closeAt(AUTO_CLOSE_AT);

		patch(requester, "/api/tickets/" + resolved.id() + "/status",
				new ChangeStatusRequest(TicketStatus.IN_PROGRESS, "Не помогло", null, resolved.version()))
				.expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("VERSION_CONFLICT");
	}

	@Test
	void manuallyClosedTicketIsNotTouched() {
		Long id = resolvedAt(RESOLVED_AT).id();
		mutableClock.set(RESOLVED_AT.plusSeconds(3600));
		TicketDto closed = moved(requester, id, TicketStatus.CLOSED, null, null);
		int historySize = history(requester, id).size();

		closeAt(Instant.parse("2030-06-10T07:00:00Z"));

		TicketDto after = load(requester, id);
		assertThat(after.closedAt()).isEqualTo(closed.closedAt());
		assertThat(after.version()).isEqualTo(closed.version());
		assertThat(history(requester, id)).hasSize(historySize);
	}

	@Test
	void ticketInProgressIsNotClosed() {
		mutableClock.set(RESOLVED_AT);
		Long id = createTicket(requester).id();
		moved(operator, id, TicketStatus.IN_PROGRESS, null, null);
		jdbc.update("UPDATE ticket SET auto_close_at = ? WHERE id = ?",
				OffsetDateTime.ofInstant(RESOLVED_AT.minusSeconds(60), ZoneOffset.UTC), id);

		job.closeDue();

		assertThat(load(requester, id).status()).isEqualTo(TicketStatus.IN_PROGRESS);
	}

	private TicketDto resolvedAt(Instant instant) {
		mutableClock.set(instant);
		Long id = createTicket(requester).id();
		moved(operator, id, TicketStatus.IN_PROGRESS, null, null);
		return moved(operator, id, TicketStatus.RESOLVED, null, "Исправлено");
	}

	private void closeAt(Instant instant) {
		mutableClock.set(instant);
		job.closeDue();
	}
}
