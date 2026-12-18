package com.helpdesk.ticket.service

import com.helpdesk.common.event.TicketStatusChangedEvent
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketStatus
import com.helpdesk.ticket.repository.TicketRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.context.ApplicationEventPublisher
import org.springframework.jdbc.core.JdbcTemplate
import spock.lang.Specification

class AutoCloseJobSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')

	def jdbc = Mock(JdbcTemplate)
	def ticketRepository = Mock(TicketRepository)
	def support = Mock(TicketSupport)
	def publisher = Mock(ApplicationEventPublisher)
	def job = new AutoCloseJob(jdbc, ticketRepository, support, Clock.fixed(NOW, ZoneOffset.UTC), publisher)

	def "просроченная решенная заявка закрывается от имени Системы"() {
		given:
		def ticket = new Ticket(id: 10L, status: TicketStatus.RESOLVED, resolvedAt: NOW.minusSeconds(100),
				autoCloseAt: NOW)

		when:
		job.closeDue()

		then:
		1 * jdbc.queryForList(*_) >> [10L]
		1 * ticketRepository.findAllById([10L]) >> [ticket]
		1 * support.addHistory(ticket, TicketStatus.RESOLVED, TicketStatus.CLOSED, null, null, NOW)
		1 * publisher.publishEvent(new TicketStatusChangedEvent(10L, null, TicketStatus.RESOLVED, TicketStatus.CLOSED,
				null, NOW))
		ticket.status == TicketStatus.CLOSED
		ticket.closedAt == NOW
		ticket.autoCloseAt == null
		ticket.updatedAt == NOW
	}

	def "без просроченных заявок репозиторий не вызывается"() {
		when:
		job.closeDue()

		then:
		1 * jdbc.queryForList(*_) >> []
		0 * ticketRepository.findAllById(_)
		0 * support._
	}
}
