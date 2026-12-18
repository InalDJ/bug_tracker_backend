package com.helpdesk.report.dto;

import com.helpdesk.ticket.entity.TicketStatus;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Сводка отчета. Неизменяема: значение хранится в кэше. */
public record ReportSummaryDto(ReportPeriodDto period, long total, Map<TicketStatus, Long> byStatus, long closed,
		Double avgResolutionMinutes, Double avgFirstResponseMinutes, ReportSlaDto sla, ReportRatingDto rating,
		List<CategoryReportRowDto> byCategory, List<PriorityReportRowDto> byPriority,
		List<AssigneeReportRowDto> byAssignee, List<TimelinePointDto> timeline) {

	public ReportSummaryDto {
		Map<TicketStatus, Long> ordered = new LinkedHashMap<>();
		for (TicketStatus status : TicketStatus.values()) {
			ordered.put(status, byStatus.getOrDefault(status, 0L));
		}
		byStatus = Collections.unmodifiableMap(ordered);
		byCategory = List.copyOf(byCategory);
		byPriority = List.copyOf(byPriority);
		byAssignee = List.copyOf(byAssignee);
		timeline = List.copyOf(timeline);
	}
}
