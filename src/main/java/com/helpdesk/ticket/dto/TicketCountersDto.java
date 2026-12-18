package com.helpdesk.ticket.dto;

public record TicketCountersDto(
		long unassigned,
		long myActive,
		long awaitingRequester,
		long resolvedAwaitingConfirmation,
		long slaWarning,
		long slaBreached) {
}
