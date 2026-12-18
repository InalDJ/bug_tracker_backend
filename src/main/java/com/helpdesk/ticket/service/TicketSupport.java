package com.helpdesk.ticket.service;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketEvent;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.entity.TicketStatusHistory;
import com.helpdesk.ticket.repository.TicketEventRepository;
import com.helpdesk.ticket.repository.TicketRepository;
import com.helpdesk.ticket.repository.TicketStatusHistoryRepository;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Общие операции над заявкой; вызываются внутри транзакции сервиса. */
@Component
public class TicketSupport {

	private final TicketRepository ticketRepository;
	private final UserRepository userRepository;
	private final TicketStatusHistoryRepository historyRepository;
	private final TicketEventRepository eventRepository;
	private final TicketMapper mapper;
	private final Clock clock;

	public TicketSupport(TicketRepository ticketRepository, UserRepository userRepository,
			TicketStatusHistoryRepository historyRepository, TicketEventRepository eventRepository,
			TicketMapper mapper, Clock clock) {
		this.ticketRepository = ticketRepository;
		this.userRepository = userRepository;
		this.historyRepository = historyRepository;
		this.eventRepository = eventRepository;
		this.mapper = mapper;
		this.clock = clock;
	}

	public TicketActor actor(AuthUser user) {
		Set<Long> groupIds = user.role() == UserRole.EXECUTOR
				? userRepository.findById(user.id()).orElseThrow().getGroups().stream()
						.map(ExecutorGroup::getId)
						.collect(Collectors.toSet())
				: Set.of();
		return new TicketActor(user.id(), user.role(), groupIds);
	}

	public Ticket requireVisible(Long id, TicketActor actor) {
		Ticket ticket = ticketRepository.findById(id)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Заявка не найдена."));
		if (!TicketAccessPolicy.canSee(actor, ticket)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав.");
		}
		return ticket;
	}

	public void checkVersion(Ticket ticket, Long version) {
		if (version != null && version != ticket.getVersion()) {
			throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
					"Заявка изменена другим пользователем. Обновите страницу.");
		}
	}

	public void recordFirstResponse(Ticket ticket, TicketActor actor, Instant now) {
		if (!TicketAccessPolicy.isStaff(actor.role()) || ticket.getFirstResponseAt() != null) {
			return;
		}
		ticket.setFirstResponseAt(now);
		if (now.isAfter(ticket.getResponseDueAt())) {
			ticket.setResponseBreachedAt(ticket.getResponseDueAt());
		}
	}

	public void addEvent(Ticket ticket, TicketEventType type, Long actorId, String oldValue, String newValue,
			Instant now) {
		TicketEvent event = new TicketEvent();
		event.setTicketId(ticket.getId());
		event.setType(type);
		event.setActorId(actorId);
		event.setOldValue(oldValue);
		event.setNewValue(newValue);
		event.setCreatedAt(now);
		eventRepository.save(event);
	}

	public void addHistory(Ticket ticket, TicketStatus from, TicketStatus to, Long changedBy, Long commentId,
			Instant now) {
		TicketStatusHistory history = new TicketStatusHistory();
		history.setTicketId(ticket.getId());
		history.setFromStatus(from);
		history.setToStatus(to);
		history.setChangedBy(changedBy);
		history.setCommentId(commentId);
		history.setChangedAt(now);
		historyRepository.save(history);
	}

	public TicketDto finish(Ticket ticket, TicketActor actor, Instant now) {
		ticket.setUpdatedAt(now);
		// flush до маппинга, чтобы в ответе была новая version
		ticketRepository.flush();
		return mapper.toDto(ticket, actor, now);
	}
}
