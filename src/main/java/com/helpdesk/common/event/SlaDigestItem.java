package com.helpdesk.common.event;

import com.helpdesk.ticket.dto.SlaTarget;

public record SlaDigestItem(Long ticketId, SlaTarget target, boolean breached) {
}
