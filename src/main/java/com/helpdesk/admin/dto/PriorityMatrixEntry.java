package com.helpdesk.admin.dto;

import com.helpdesk.ticket.entity.ImpactLevel;
import com.helpdesk.ticket.entity.TicketPriority;

public record PriorityMatrixEntry(ImpactLevel impact, ImpactLevel urgency, TicketPriority priority) {
}
