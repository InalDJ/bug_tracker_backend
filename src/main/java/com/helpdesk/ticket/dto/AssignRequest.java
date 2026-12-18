package com.helpdesk.ticket.dto;

public record AssignRequest(Long assigneeId, Long groupId, Long version) {
}
