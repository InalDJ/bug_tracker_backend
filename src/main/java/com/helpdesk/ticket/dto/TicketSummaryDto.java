package com.helpdesk.ticket.dto;

import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.dto.GroupRefDto;
import com.helpdesk.user.dto.UserShortDto;
import java.time.Instant;

public record TicketSummaryDto(
		Long id,
		String number,
		String title,
		TicketStatus status,
		TicketPriority priority,
		CategoryRefDto category,
		UserShortDto requester,
		UserShortDto assignee,
		GroupRefDto group,
		Instant createdAt,
		Instant updatedAt,
		SlaBriefDto sla) {
}
