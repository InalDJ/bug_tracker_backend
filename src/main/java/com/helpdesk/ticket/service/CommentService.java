package com.helpdesk.ticket.service;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.event.CommentAddedEvent;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.common.util.TextRules;
import com.helpdesk.ticket.dto.CommentCreateRequest;
import com.helpdesk.ticket.dto.CommentDto;
import com.helpdesk.ticket.dto.StatusHistoryDto;
import com.helpdesk.ticket.dto.TicketEventDto;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketComment;
import com.helpdesk.ticket.entity.TicketEvent;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.repository.TicketCommentRepository;
import com.helpdesk.ticket.repository.TicketEventRepository;
import com.helpdesk.ticket.repository.TicketRepository;
import com.helpdesk.ticket.repository.TicketStatusHistoryRepository;
import com.helpdesk.user.entity.UserRole;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Лента заявки: комментарии, история статусов, события. */
@Service
public class CommentService {

	private static final int MAX_BODY = 4000;
	private static final Set<TicketEventType> REQUESTER_EVENTS = EnumSet.of(TicketEventType.ASSIGNEE_CHANGED,
			TicketEventType.CATEGORY_CHANGED, TicketEventType.PRIORITY_CHANGED);

	private final TicketSupport support;
	private final TicketRepository ticketRepository;
	private final TicketCommentRepository commentRepository;
	private final TicketStatusHistoryRepository historyRepository;
	private final TicketEventRepository eventRepository;
	private final TicketMapper mapper;
	private final Clock clock;
	private final ApplicationEventPublisher publisher;

	public CommentService(TicketSupport support, TicketRepository ticketRepository,
			TicketCommentRepository commentRepository, TicketStatusHistoryRepository historyRepository,
			TicketEventRepository eventRepository, TicketMapper mapper, Clock clock,
			ApplicationEventPublisher publisher) {
		this.support = support;
		this.ticketRepository = ticketRepository;
		this.commentRepository = commentRepository;
		this.historyRepository = historyRepository;
		this.eventRepository = eventRepository;
		this.mapper = mapper;
		this.clock = clock;
		this.publisher = publisher;
	}

	@Transactional(readOnly = true)
	public List<CommentDto> list(AuthUser user, Long ticketId) {
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(ticketId, actor);
		return mapper.toComments(commentRepository.findByTicketIdOrderByCreatedAtAscIdAsc(ticketId).stream()
				.filter(c -> TicketAccessPolicy.commentVisible(actor.role(), c.isInternal()))
				.toList(), ticket, actor);
	}

	@Transactional
	public CommentDto add(AuthUser user, Long ticketId, CommentCreateRequest request) {
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(ticketId, actor);
		if (request.internal() == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Некорректный запрос.");
		}
		boolean internal = request.internal();
		String body = request.body() == null ? "" : request.body();
		if (body.trim().isEmpty()) {
			throw invalidBody("Введите текст");
		}
		if (body.length() > MAX_BODY) {
			throw invalidBody("Не более 4000 символов");
		}
		if (!TextRules.isMultiLine(body)) {
			throw invalidBody("Недопустимые символы");
		}
		if (TicketAccessPolicy.isTerminal(ticket.getStatus())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TICKET_CLOSED", "Заявка закрыта.");
		}
		if (internal && !TicketAccessPolicy.isStaff(actor.role())) {
			throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав.");
		}

		Instant now = clock.instant();
		TicketComment comment = new TicketComment();
		comment.setTicketId(ticket.getId());
		comment.setAuthorId(actor.id());
		comment.setBody(body);
		comment.setInternal(internal);
		comment.setCreatedAt(now);
		TicketComment saved = commentRepository.save(comment);
		support.recordFirstResponse(ticket, actor, now);
		if (!internal && ticket.getStatus() == TicketStatus.AWAITING_REQUESTER
				&& TicketAccessPolicy.isOwner(actor, ticket)) {
			support.addHistory(ticket, ticket.getStatus(), TicketStatus.IN_PROGRESS, actor.id(), null, now);
			ticket.setStatus(TicketStatus.IN_PROGRESS);
		}
		ticket.setUpdatedAt(now);
		ticketRepository.flush();
		if (!internal) {
			publisher.publishEvent(new CommentAddedEvent(ticket.getId(), actor.id(), body, now));
		}
		return mapper.toComments(List.of(saved), ticket, actor).get(0);
	}

	@Transactional(readOnly = true)
	public List<StatusHistoryDto> history(AuthUser user, Long ticketId) {
		TicketActor actor = support.actor(user);
		support.requireVisible(ticketId, actor);
		return mapper.toHistory(historyRepository.findByTicketIdOrderByChangedAtAscIdAsc(ticketId), actor);
	}

	@Transactional(readOnly = true)
	public List<TicketEventDto> events(AuthUser user, Long ticketId) {
		TicketActor actor = support.actor(user);
		support.requireVisible(ticketId, actor);
		List<TicketEvent> events = eventRepository.findByTicketIdOrderByCreatedAtAscIdAsc(ticketId).stream()
				.filter(e -> actor.role() != UserRole.REQUESTER || REQUESTER_EVENTS.contains(e.getType()))
				.toList();
		return mapper.toEvents(events);
	}

	private static ApiException invalidBody(String message) {
		return Problems.validation(List.of(new ApiFieldError("body", message)));
	}
}
