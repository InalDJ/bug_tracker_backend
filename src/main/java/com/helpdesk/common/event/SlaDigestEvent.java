package com.helpdesk.common.event;

import java.time.Instant;
import java.util.List;

/** Все отметки SLA одного прогона. */
public record SlaDigestEvent(List<SlaDigestItem> items, Instant occurredAt) {
}
