package com.helpdesk.catalog.dto;

import com.helpdesk.ticket.entity.TicketPriority;

public record CategoryUpsertRequest(
		String name,
		Long parentId,
		Integer slaResponseMinutes,
		Integer slaResolutionMinutes,
		TicketPriority defaultPriority,
		Boolean active) {
}
