package com.helpdesk.routing.service;

import com.helpdesk.routing.repository.RoutingRepository;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.service.TicketSupport;
import com.helpdesk.user.repository.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Автоназначение заявки; вызывается внутри транзакции сервиса. Не является первой реакцией. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class RoutingService {

	private final RoutingStrategy strategy;
	private final RoutingRepository routingRepository;
	private final TicketSupport support;
	private final UserRepository userRepository;

	public RoutingService(RoutingStrategy strategy, RoutingRepository routingRepository, TicketSupport support,
			UserRepository userRepository) {
		this.strategy = strategy;
		this.routingRepository = routingRepository;
		this.support = support;
		this.userRepository = userRepository;
	}

	public void route(Ticket ticket, Instant now) {
		if (ticket.getCategoryId() == null) {
			failed(ticket, "Не указана категория", now);
			return;
		}
		Optional<RoutingResult> found = strategy.findAssignee(ticket);
		if (found.isEmpty()) {
			failed(ticket, "Нет доступных исполнителей", now);
			return;
		}
		RoutingResult result = found.get();
		// кандидата могли деактивировать после выбора стратегией
		if (!Boolean.TRUE.equals(userRepository.lockAssignable(result.assigneeId()))) {
			ticket.setGroupId(result.groupId());
			failed(ticket, "Нет доступных исполнителей", now);
			return;
		}
		ticket.setAssigneeId(result.assigneeId());
		ticket.setGroupId(result.groupId());
		routingRepository.touchLastAssigned(result.assigneeId(), now);
		support.addEvent(ticket, TicketEventType.AUTO_ASSIGNED, null, null,
				result.assigneeName() + " (" + result.groupName() + ")", now);
	}

	private void failed(Ticket ticket, String reason, Instant now) {
		support.addEvent(ticket, TicketEventType.ROUTING_FAILED, null, null, reason, now);
	}
}
