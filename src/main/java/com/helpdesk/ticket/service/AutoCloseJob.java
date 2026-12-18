package com.helpdesk.ticket.service;

import com.helpdesk.common.event.TicketStatusChangedEvent;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Закрывает просроченные RESOLVED от имени Системы. */
@Component
public class AutoCloseJob {

	private static final String DUE = """
			SELECT id FROM ticket
			WHERE status = 'RESOLVED' AND auto_close_at <= ?
			ORDER BY id
			LIMIT 500
			FOR NO KEY UPDATE SKIP LOCKED
			""";

	private final JdbcTemplate jdbc;
	private final TicketRepository ticketRepository;
	private final TicketSupport support;
	private final Clock clock;
	private final ApplicationEventPublisher publisher;

	public AutoCloseJob(JdbcTemplate jdbc, TicketRepository ticketRepository, TicketSupport support, Clock clock,
			ApplicationEventPublisher publisher) {
		this.jdbc = jdbc;
		this.ticketRepository = ticketRepository;
		this.support = support;
		this.clock = clock;
		this.publisher = publisher;
	}

	@Scheduled(fixedDelay = 5, timeUnit = TimeUnit.MINUTES)
	@Transactional
	public void closeDue() {
		Instant now = clock.instant();
		List<Long> ids = jdbc.queryForList(DUE, Long.class, OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
		if (ids.isEmpty()) {
			return;
		}
		// строки уже заблокированы этой транзакцией
		for (Ticket ticket : ticketRepository.findAllById(ids)) {
			support.addHistory(ticket, TicketStatus.RESOLVED, TicketStatus.CLOSED, null, null, now);
			ticket.setClosedAt(now);
			ticket.setAutoCloseAt(null);
			ticket.setStatus(TicketStatus.CLOSED);
			ticket.setUpdatedAt(now);
			publisher.publishEvent(new TicketStatusChangedEvent(ticket.getId(), null, TicketStatus.RESOLVED,
					TicketStatus.CLOSED, null, now));
		}
	}
}
