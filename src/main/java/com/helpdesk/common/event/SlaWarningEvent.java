package com.helpdesk.common.event;

import java.time.Instant;

public record SlaWarningEvent(Long ticketId, Instant occurredAt) {
}
