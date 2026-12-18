package com.helpdesk.ticket.service;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.ticket.entity.Ticket;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Порт к модулю вложений; реализует AttachmentMapper. */
@FunctionalInterface
public interface CommentAttachments {

	Map<Long, List<AttachmentDto>> forComments(Ticket ticket, TicketActor actor, Collection<Long> commentIds);
}
