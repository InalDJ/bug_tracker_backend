package com.helpdesk.catalog.dto;

import com.helpdesk.ticket.entity.TicketPriority;
import java.util.List;

public record CategoryDto(
		Long id,
		String name,
		Long parentId,
		boolean active,
		Integer slaResponseMinutes,
		Integer slaResolutionMinutes,
		int effectiveSlaResponseMinutes,
		int effectiveSlaResolutionMinutes,
		TicketPriority defaultPriority,
		List<Long> groupIds,
		List<CategoryDto> children) {
}
