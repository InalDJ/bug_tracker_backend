package com.helpdesk.common.event;

import java.time.Instant;

public record TicketEscalatedEvent(Long ticketId, Long actorId, String reason, Instant occurredAt) {
}
