package com.helpdesk.ticket.service;

import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketStatus;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TicketStatusMachine {

	private static final Map<TicketStatus, Set<TicketStatus>> MATRIX = new EnumMap<>(TicketStatus.class);

	static {
		MATRIX.put(TicketStatus.NEW, EnumSet.of(TicketStatus.IN_PROGRESS, TicketStatus.CANCELLED));
		MATRIX.put(TicketStatus.IN_PROGRESS,
				EnumSet.of(TicketStatus.AWAITING_REQUESTER, TicketStatus.RESOLVED, TicketStatus.CANCELLED));
		MATRIX.put(TicketStatus.AWAITING_REQUESTER, EnumSet.of(TicketStatus.IN_PROGRESS));
		MATRIX.put(TicketStatus.RESOLVED, EnumSet.of(TicketStatus.IN_PROGRESS, TicketStatus.CLOSED));
		MATRIX.put(TicketStatus.CLOSED, EnumSet.noneOf(TicketStatus.class));
		MATRIX.put(TicketStatus.CANCELLED, EnumSet.noneOf(TicketStatus.class));
	}

	private TicketStatusMachine() {
	}

	public static boolean isValid(TicketStatus from, TicketStatus to) {
		return MATRIX.get(from).contains(to);
	}

	/** Переходы перечислены в порядке объявления статусов. */
	public static List<TicketStatus> allowedTransitions(TicketActor actor, Ticket t) {
		return MATRIX.get(t.getStatus()).stream()
				.filter(to -> isAllowed(actor, t, to))
				.toList();
	}

	private static boolean isAllowed(TicketActor actor, Ticket t, TicketStatus to) {
		boolean staff = TicketAccessPolicy.isStaff(actor.role());
		boolean manager = TicketAccessPolicy.isManager(actor.role());
		boolean owner = TicketAccessPolicy.isOwner(actor, t);
		return switch (t.getStatus()) {
			case NEW -> to == TicketStatus.IN_PROGRESS ? staff : manager || owner;
			case IN_PROGRESS -> to == TicketStatus.CANCELLED ? manager : staff;
			case AWAITING_REQUESTER -> staff;
			case RESOLVED -> manager || owner;
			case CLOSED, CANCELLED -> false;
		};
	}
}
