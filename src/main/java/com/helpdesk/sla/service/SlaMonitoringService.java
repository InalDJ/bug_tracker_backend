package com.helpdesk.sla.service;

import com.helpdesk.common.event.SlaBreachedEvent;
import com.helpdesk.common.event.SlaDigestEvent;
import com.helpdesk.common.event.SlaDigestItem;
import com.helpdesk.common.event.SlaWarningEvent;
import com.helpdesk.ticket.dto.SlaTarget;
import com.helpdesk.ticket.entity.TicketEvent;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.repository.TicketEventRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Отметки предупреждения и нарушения SLA. Пишутся JDBC без изменения version и updated_at:
 * отметка - не изменение заявки пользователем.
 */
@Service
public class SlaMonitoringService {

	private static final String MARK = """
			WITH due AS (
			    SELECT id FROM ticket
			    WHERE status IN ('NEW', 'IN_PROGRESS', 'AWAITING_REQUESTER')
			      AND %s
			    ORDER BY id
			    LIMIT 500
			    FOR NO KEY UPDATE SKIP LOCKED
			)
			UPDATE ticket t SET %s
			FROM due
			WHERE t.id = due.id
			RETURNING t.id
			""";

	private static final String RESPONSE_WARNING = MARK.formatted(
			"first_response_at IS NULL AND response_warned_at IS NULL AND response_warning_at <= ?",
			"response_warned_at = ?");

	private static final String RESOLUTION_WARNING = MARK.formatted(
			"resolved_at IS NULL AND resolution_warned_at IS NULL AND resolution_warning_at <= ?",
			"resolution_warned_at = ?");

	private static final String RESPONSE_BREACH = MARK.formatted(
			"first_response_at IS NULL AND response_breached_at IS NULL AND response_due_at <= ?",
			"response_breached_at = response_due_at");

	private static final String RESOLUTION_BREACH = MARK.formatted(
			"resolved_at IS NULL AND resolution_breached_at IS NULL AND resolution_due_at <= ?",
			"resolution_breached_at = resolution_due_at");

	private final JdbcTemplate jdbc;
	private final TicketEventRepository eventRepository;
	private final Clock clock;
	private final ApplicationEventPublisher publisher;

	public SlaMonitoringService(JdbcTemplate jdbc, TicketEventRepository eventRepository, Clock clock,
			ApplicationEventPublisher publisher) {
		this.jdbc = jdbc;
		this.eventRepository = eventRepository;
		this.clock = clock;
		this.publisher = publisher;
	}

	/** Предупреждения раньше нарушений: после простоя в одном прогоне появляются оба события. */
	@Scheduled(fixedDelayString = "${app.sla.check-interval}")
	@Transactional
	public void check() {
		Instant now = clock.instant();
		OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
		List<Long> responseWarned = mark(RESPONSE_WARNING, TicketEventType.SLA_WARNING, SlaTarget.RESPONSE, now, at, at);
		List<Long> resolutionWarned = mark(RESOLUTION_WARNING, TicketEventType.SLA_WARNING, SlaTarget.RESOLUTION, now,
				at, at);
		List<Long> responseBreached = mark(RESPONSE_BREACH, TicketEventType.SLA_BREACHED, SlaTarget.RESPONSE, now, at);
		List<Long> resolutionBreached = mark(RESOLUTION_BREACH, TicketEventType.SLA_BREACHED, SlaTarget.RESOLUTION,
				now, at);

		Stream.concat(responseWarned.stream(), resolutionWarned.stream()).distinct()
				.forEach(id -> publisher.publishEvent(new SlaWarningEvent(id, now)));
		Stream.concat(responseBreached.stream(), resolutionBreached.stream()).distinct()
				.forEach(id -> publisher.publishEvent(new SlaBreachedEvent(id, now)));

		List<SlaDigestItem> items = new ArrayList<>();
		responseWarned.forEach(id -> items.add(new SlaDigestItem(id, SlaTarget.RESPONSE, false)));
		resolutionWarned.forEach(id -> items.add(new SlaDigestItem(id, SlaTarget.RESOLUTION, false)));
		responseBreached.forEach(id -> items.add(new SlaDigestItem(id, SlaTarget.RESPONSE, true)));
		resolutionBreached.forEach(id -> items.add(new SlaDigestItem(id, SlaTarget.RESOLUTION, true)));
		if (!items.isEmpty()) {
			publisher.publishEvent(new SlaDigestEvent(List.copyOf(items), now));
		}
	}

	private List<Long> mark(String sql, TicketEventType type, SlaTarget target, Instant now, Object... params) {
		List<Long> ids = jdbc.queryForList(sql, Long.class, params);
		if (!ids.isEmpty()) {
			eventRepository.saveAll(ids.stream().map(id -> event(id, type, target, now)).toList());
		}
		return ids;
	}

	private static TicketEvent event(Long ticketId, TicketEventType type, SlaTarget target, Instant now) {
		TicketEvent event = new TicketEvent();
		event.setTicketId(ticketId);
		event.setType(type);
		event.setNewValue(target.name());
		event.setCreatedAt(now);
		return event;
	}
}
