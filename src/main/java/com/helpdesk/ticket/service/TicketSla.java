package com.helpdesk.ticket.service;

import com.helpdesk.ticket.dto.SlaBriefDto;
import com.helpdesk.ticket.dto.SlaInfoDto;
import com.helpdesk.ticket.dto.SlaState;
import com.helpdesk.ticket.dto.SlaTarget;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketStatus;
import java.time.Instant;

public final class TicketSla {

	private TicketSla() {
	}

	public static boolean isActive(TicketStatus status) {
		return status == TicketStatus.NEW || status == TicketStatus.IN_PROGRESS
				|| status == TicketStatus.AWAITING_REQUESTER;
	}

	/** Сохраненная отметка нарушения или вычисленная при чтении. */
	public static Instant responseBreachedAt(Ticket t, Instant now) {
		if (t.getResponseBreachedAt() != null) {
			return t.getResponseBreachedAt();
		}
		return isActive(t.getStatus()) && t.getFirstResponseAt() == null && reached(t.getResponseDueAt(), now)
				? t.getResponseDueAt() : null;
	}

	public static Instant resolutionBreachedAt(Ticket t, Instant now) {
		if (t.getResolutionBreachedAt() != null) {
			return t.getResolutionBreachedAt();
		}
		return isActive(t.getStatus()) && reached(t.getResolutionDueAt(), now) ? t.getResolutionDueAt() : null;
	}

	public static SlaState state(Ticket t, Instant now) {
		if (t.getStatus() == TicketStatus.CANCELLED) {
			return SlaState.NOT_APPLICABLE;
		}
		if (responseBreachedAt(t, now) != null || resolutionBreachedAt(t, now) != null) {
			return SlaState.BREACHED;
		}
		if (t.getStatus() == TicketStatus.RESOLVED || t.getStatus() == TicketStatus.CLOSED) {
			return SlaState.MET;
		}
		boolean warning = t.getFirstResponseAt() == null && reached(t.getResponseWarningAt(), now)
				|| reached(t.getResolutionWarningAt(), now);
		return warning ? SlaState.WARNING : SlaState.OK;
	}

	public static SlaBriefDto brief(Ticket t, Instant now) {
		SlaTarget target = activeTarget(t);
		return new SlaBriefDto(state(t, now), target, activeDueAt(t, target));
	}

	public static SlaInfoDto info(Ticket t, Instant now) {
		SlaTarget target = activeTarget(t);
		return new SlaInfoDto(state(t, now), target, activeDueAt(t, target), t.getResponseDueAt(),
				t.getResolutionDueAt(), t.getFirstResponseAt(), responseBreachedAt(t, now),
				resolutionBreachedAt(t, now));
	}

	private static SlaTarget activeTarget(Ticket t) {
		if (!isActive(t.getStatus())) {
			return null;
		}
		return t.getFirstResponseAt() == null ? SlaTarget.RESPONSE : SlaTarget.RESOLUTION;
	}

	private static Instant activeDueAt(Ticket t, SlaTarget target) {
		if (target == null) {
			return null;
		}
		return target == SlaTarget.RESPONSE ? t.getResponseDueAt() : t.getResolutionDueAt();
	}

	private static boolean reached(Instant moment, Instant now) {
		return !now.isBefore(moment);
	}
}
