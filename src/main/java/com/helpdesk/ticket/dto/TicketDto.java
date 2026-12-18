package com.helpdesk.ticket.dto;

import com.helpdesk.ticket.entity.ImpactLevel;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.dto.GroupRefDto;
import com.helpdesk.user.dto.UserShortDto;
import java.time.Instant;
import java.util.List;

public record TicketDto(
		Long id,
		String number,
		String title,
		String description,
		TicketStatus status,
		TicketPriority priority,
		ImpactLevel impact,
		ImpactLevel urgency,
		CategoryRefDto category,
		UserShortDto requester,
		UserShortDto assignee,
		GroupRefDto group,
		String resolution,
		Instant createdAt,
		Instant updatedAt,
		Instant resolvedAt,
		Instant closedAt,
		Instant autoCloseAt,
		SlaInfoDto sla,
		RatingDto rating,
		List<TicketStatus> allowedTransitions,
		TicketPermissionsDto permissions,
		long version) {
}
