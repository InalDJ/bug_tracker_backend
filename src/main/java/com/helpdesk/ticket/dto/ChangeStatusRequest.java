package com.helpdesk.ticket.dto;

import com.helpdesk.ticket.entity.TicketStatus;

public record ChangeStatusRequest(TicketStatus status, String comment, String resolution, Long version) {
}
