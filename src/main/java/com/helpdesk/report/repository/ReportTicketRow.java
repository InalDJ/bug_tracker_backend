package com.helpdesk.report.repository;

import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import java.time.Instant;

/** Строка заявки когорты; категория уже свернута в корневую. */
public record ReportTicketRow(long id, TicketStatus status, TicketPriority priority, Long rootCategoryId,
		String rootCategoryName, Long assigneeId, String assigneeName, Instant createdAt, Instant firstResponseAt,
		Instant resolvedAt, boolean responseBreached, boolean resolutionBreached, Integer rating) {
}
