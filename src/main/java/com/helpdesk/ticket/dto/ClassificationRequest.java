package com.helpdesk.ticket.dto;

import com.helpdesk.ticket.entity.ImpactLevel;
import com.helpdesk.ticket.entity.TicketPriority;

public record ClassificationRequest(Long categoryId, TicketPriority priority, ImpactLevel impact, ImpactLevel urgency,
		Long version) {
}
