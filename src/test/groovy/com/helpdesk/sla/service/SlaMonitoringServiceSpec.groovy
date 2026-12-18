package com.helpdesk.sla.service

import com.helpdesk.common.event.SlaBreachedEvent
import com.helpdesk.common.event.SlaDigestEvent
import com.helpdesk.common.event.SlaDigestItem
import com.helpdesk.common.event.SlaWarningEvent
import com.helpdesk.ticket.dto.SlaTarget
import com.helpdesk.ticket.entity.TicketEvent
import com.helpdesk.ticket.entity.TicketEventType
import com.helpdesk.ticket.repository.TicketEventRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.context.ApplicationEventPublisher
import org.springframework.jdbc.core.JdbcTemplate
import spock.lang.Specification

class SlaMonitoringServiceSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')

	def jdbc = Mock(JdbcTemplate)
	def eventRepository = Mock(TicketEventRepository)
	def publisher = Mock(ApplicationEventPublisher)
	def service = new SlaMonitoringService(jdbc, eventRepository, Clock.fixed(NOW, ZoneOffset.UTC), publisher)

	def "по событию на различную заявку и одна сводка за прогон"() {
		given:
		def results = [[1L], [1L, 2L], [1L], []]
		List published = []

		when:
		service.check()

		then:
		4 * jdbc.queryForList(*_) >> { results.remove(0) }
		4 * publisher.publishEvent(_) >> { args -> published << args[0] }
		published == [new SlaWarningEvent(1L, NOW), new SlaWarningEvent(2L, NOW), new SlaBreachedEvent(1L, NOW),
				new SlaDigestEvent([new SlaDigestItem(1L, SlaTarget.RESPONSE, false),
						new SlaDigestItem(1L, SlaTarget.RESOLUTION, false),
						new SlaDigestItem(2L, SlaTarget.RESOLUTION, false),
						new SlaDigestItem(1L, SlaTarget.RESPONSE, true)], NOW)]
	}

	def "четыре прохода по порядку пишут события"() {
		given:
		List<String> queries = []
		List<TicketEvent> events = []
		def results = [[1L], [2L], [3L, 4L], [5L]]

		when:
		service.check()

		then:
		4 * jdbc.queryForList(*_) >> { args ->
			queries << args[0]
			results[queries.size() - 1]
		}
		4 * eventRepository.saveAll(_) >> { args ->
			events.addAll(args[0])
			args[0]
		}
		queries[0].contains('SET response_warned_at = ?')
		queries[1].contains('SET resolution_warned_at = ?')
		queries[2].contains('SET response_breached_at = response_due_at')
		queries[3].contains('SET resolution_breached_at = resolution_due_at')
		events*.ticketId == [1L, 2L, 3L, 4L, 5L]
		events*.type == [TicketEventType.SLA_WARNING, TicketEventType.SLA_WARNING, TicketEventType.SLA_BREACHED,
				TicketEventType.SLA_BREACHED, TicketEventType.SLA_BREACHED]
		events*.newValue == ['RESPONSE', 'RESOLUTION', 'RESPONSE', 'RESPONSE', 'RESOLUTION']
		events.every { it.actorId == null && it.oldValue == null && it.createdAt == NOW }
	}

	def "без отметок события не сохраняются"() {
		when:
		service.check()

		then:
		4 * jdbc.queryForList(*_) >> []
		0 * eventRepository.saveAll(_)
		0 * publisher.publishEvent(_)
	}
}
