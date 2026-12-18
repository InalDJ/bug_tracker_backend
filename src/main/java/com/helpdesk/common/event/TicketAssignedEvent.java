package com.helpdesk.common.event;

import java.time.Instant;

public record TicketAssignedEvent(Long ticketId, Long actorId, Long prevAssigneeId, Long prevGroupId,
		Instant occurredAt) {
}
