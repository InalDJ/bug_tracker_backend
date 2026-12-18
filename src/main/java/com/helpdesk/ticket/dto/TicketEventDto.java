package com.helpdesk.ticket.dto;

import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.user.dto.UserShortDto;
import java.time.Instant;

public record TicketEventDto(
		Long id,
		TicketEventType type,
		UserShortDto actor,
		String oldValue,
		String newValue,
		Instant createdAt) {
}
