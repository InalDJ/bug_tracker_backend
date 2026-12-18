package com.helpdesk.ticket.service;

import com.helpdesk.ticket.dto.TicketPermissionsDto;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.entity.UserRole;

public final class TicketAccessPolicy {

	private TicketAccessPolicy() {
	}

	public static boolean isStaff(UserRole role) {
		return role == UserRole.OPERATOR || role == UserRole.EXECUTOR || role == UserRole.ADMIN;
	}

	public static boolean isManager(UserRole role) {
		return role == UserRole.OPERATOR || role == UserRole.ADMIN;
	}

	public static boolean isOwner(TicketActor actor, Ticket t) {
		return actor.role() == UserRole.REQUESTER && actor.id().equals(t.getRequesterId());
	}

	public static boolean isTerminal(TicketStatus status) {
		return status == TicketStatus.CLOSED || status == TicketStatus.CANCELLED;
	}

	public static boolean canSee(TicketActor actor, Ticket t) {
		if (actor.role() == UserRole.ANALYST) {
			return false;
		}
		return actor.id().equals(t.getRequesterId())
				|| isManager(actor.role())
				|| actor.role() == UserRole.EXECUTOR && (actor.id().equals(t.getAssigneeId())
						|| t.getGroupId() != null && actor.groupIds().contains(t.getGroupId()));
	}

	public static boolean commentVisible(UserRole role, boolean internal) {
		return !internal || role != UserRole.REQUESTER;
	}

	public static boolean canDeleteAttachment(TicketActor actor, Ticket t, Long uploaderId) {
		return !isTerminal(t.getStatus()) && (actor.role() == UserRole.ADMIN || actor.id().equals(uploaderId));
	}

	public static TicketPermissionsDto permissions(TicketActor actor, Ticket t) {
		boolean open = !isTerminal(t.getStatus());
		return new TicketPermissionsDto(
				open,
				isStaff(actor.role()) && open,
				isStaff(actor.role()) && open,
				isManager(actor.role()) && open,
				isOwner(actor, t) && t.getStatus() == TicketStatus.CLOSED && t.getRating() == null,
				open,
				actor.role() == UserRole.ADMIN && open);
	}
}
