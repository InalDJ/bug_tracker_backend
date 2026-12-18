package com.helpdesk.common.event;

import java.time.Instant;

public record TicketCreatedEvent(Long ticketId, Long actorId, Instant occurredAt) {
}
