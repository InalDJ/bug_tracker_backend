package com.helpdesk.ticket.service;

import com.helpdesk.ticket.dto.SlaState;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import java.time.LocalDate;
import java.util.List;

public record TicketFilter(
		List<TicketStatus> statuses,
		List<TicketPriority> priorities,
		Long categoryId,
		Long assigneeId,
		boolean unassigned,
		Long groupId,
		LocalDate createdFrom,
		LocalDate createdTo,
		String q,
		boolean mine,
		SlaState sla) {

	public TicketFilter {
		q = q == null || q.trim().isEmpty() ? null : q.trim();
	}
}
