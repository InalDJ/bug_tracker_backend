package com.helpdesk.report.dto;

import com.helpdesk.ticket.entity.TicketPriority;

public record PriorityReportRowDto(TicketPriority priority, long total, long closed, Double avgResolutionMinutes,
		long slaBreaches) {
}
