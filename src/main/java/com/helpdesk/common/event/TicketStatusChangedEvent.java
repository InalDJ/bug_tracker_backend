package com.helpdesk.common.event;

import com.helpdesk.ticket.entity.TicketStatus;
import java.time.Instant;

/** actorId = null - Система; comment - текст комментария перехода или null. */
public record TicketStatusChangedEvent(Long ticketId, Long actorId, TicketStatus from, TicketStatus to,
		String comment, Instant occurredAt) {
}
