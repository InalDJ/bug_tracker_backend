package com.helpdesk.ticket.dto;

import java.time.Instant;

public record SlaInfoDto(
		SlaState state,
		SlaTarget activeTarget,
		Instant activeDueAt,
		Instant responseDueAt,
		Instant resolutionDueAt,
		Instant firstResponseAt,
		Instant responseBreachedAt,
		Instant resolutionBreachedAt) {
}
