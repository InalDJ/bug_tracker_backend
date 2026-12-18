package com.helpdesk.ticket.dto;

import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.dto.UserShortDto;
import java.time.Instant;

public record StatusHistoryDto(
		Long id,
		TicketStatus fromStatus,
		TicketStatus toStatus,
		UserShortDto changedBy,
		Instant changedAt,
		String comment,
		Long commentId) {
}
