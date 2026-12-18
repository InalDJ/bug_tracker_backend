package com.helpdesk.sla.service;

import java.time.Instant;

public record SlaDeadlines(
		Instant responseDueAt,
		Instant responseWarningAt,
		Instant resolutionDueAt,
		Instant resolutionWarningAt) {
}
