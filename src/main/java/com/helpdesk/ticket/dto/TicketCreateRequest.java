package com.helpdesk.ticket.dto;

import com.helpdesk.ticket.entity.TicketPriority;

public record TicketCreateRequest(String title, String description, Long categoryId, TicketPriority priority) {
}
