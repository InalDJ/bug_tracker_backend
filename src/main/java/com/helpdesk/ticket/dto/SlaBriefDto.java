package com.helpdesk.ticket.dto;

import java.time.Instant;

public record SlaBriefDto(SlaState state, SlaTarget activeTarget, Instant activeDueAt) {
}
