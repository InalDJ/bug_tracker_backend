package com.helpdesk.common.event;

import java.time.Instant;

public record SlaBreachedEvent(Long ticketId, Instant occurredAt) {
}
