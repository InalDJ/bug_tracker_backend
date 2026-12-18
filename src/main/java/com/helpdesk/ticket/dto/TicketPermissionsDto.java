package com.helpdesk.ticket.dto;

public record TicketPermissionsDto(
		boolean canComment,
		boolean canCommentInternal,
		boolean canAssign,
		boolean canClassify,
		boolean canRate,
		boolean canAttach,
		boolean canEscalate) {
}
