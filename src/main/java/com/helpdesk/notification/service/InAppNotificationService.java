package com.helpdesk.notification.service;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.notification.dto.NotificationDto;
import com.helpdesk.notification.entity.Notification;
import com.helpdesk.notification.repository.NotificationRepository;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.repository.TicketRepository;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** In-app уведомления текущего пользователя. */
@Service
public class InAppNotificationService {

	private final NotificationRepository repository;
	private final TicketRepository ticketRepository;
	private final Clock clock;

	public InAppNotificationService(NotificationRepository repository, TicketRepository ticketRepository,
			Clock clock) {
		this.repository = repository;
		this.ticketRepository = ticketRepository;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Page<NotificationDto> list(AuthUser user, boolean unreadOnly, Pageable pageable) {
		Page<Notification> page = unreadOnly
				? repository.findByUserIdAndReadAtIsNull(user.id(), pageable)
				: repository.findByUserId(user.id(), pageable);
		List<Long> ticketIds = page.getContent().stream().map(Notification::getTicketId).filter(Objects::nonNull)
				.distinct().toList();
		Map<Long, String> numbers = new HashMap<>();
		for (Ticket ticket : ticketRepository.findAllById(ticketIds)) {
			numbers.put(ticket.getId(), ticket.getNumber());
		}
		return page.map(n -> new NotificationDto(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getTicketId(),
				n.getTicketId() == null ? null : numbers.get(n.getTicketId()), n.getCreatedAt(), n.getReadAt()));
	}

	@Transactional(readOnly = true)
	public long unreadCount(AuthUser user) {
		return repository.countByUserIdAndReadAtIsNull(user.id());
	}

	/** Повторное прочтение ничего не меняет; чужое уведомление неотличимо от отсутствующего. */
	@Transactional
	public void read(AuthUser user, Long id) {
		if (repository.markRead(id, user.id(), clock.instant()) == 0 && !repository.existsByIdAndUserId(id, user.id())) {
			throw Problems.notFound();
		}
	}

	@Transactional
	public void readAll(AuthUser user) {
		repository.markAllRead(user.id(), clock.instant());
	}
}
