package com.helpdesk.routing.service

import com.helpdesk.routing.repository.RoutingRepository
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketEventType
import com.helpdesk.ticket.service.TicketSupport
import com.helpdesk.user.repository.UserRepository
import java.time.Instant
import spock.lang.Specification

class RoutingServiceSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')

	def strategy = Mock(RoutingStrategy)
	def routingRepository = Mock(RoutingRepository)
	def support = Mock(TicketSupport)
	def userRepository = Mock(UserRepository)
	def service = new RoutingService(strategy, routingRepository, support, userRepository)

	def "без категории стратегия не вызывается"() {
		given:
		def ticket = new Ticket()

		when:
		service.route(ticket, NOW)

		then:
		0 * strategy.findAssignee(_)
		0 * routingRepository.touchLastAssigned(_, _)
		1 * support.addEvent(ticket, TicketEventType.ROUTING_FAILED, null, null, 'Не указана категория', NOW)
		ticket.assigneeId == null
	}

	def "нет доступных исполнителей"() {
		given:
		def ticket = new Ticket(categoryId: 3L)

		when:
		service.route(ticket, NOW)

		then:
		1 * strategy.findAssignee(ticket) >> Optional.empty()
		0 * routingRepository.touchLastAssigned(_, _)
		1 * support.addEvent(ticket, TicketEventType.ROUTING_FAILED, null, null, 'Нет доступных исполнителей', NOW)
		ticket.assigneeId == null
		ticket.groupId == null
	}

	def "автоназначение"() {
		given:
		def ticket = new Ticket(categoryId: 3L)

		when:
		service.route(ticket, NOW)

		then:
		1 * strategy.findAssignee(ticket) >> Optional.of(new RoutingResult(2L, 'Петров Петр', 7L, 'Сеть'))
		1 * userRepository.lockAssignable(2L) >> true
		1 * routingRepository.touchLastAssigned(2L, NOW)
		1 * support.addEvent(ticket, TicketEventType.AUTO_ASSIGNED, null, null, 'Петров Петр (Сеть)', NOW)
		ticket.assigneeId == 2L
		ticket.groupId == 7L
	}

	def "кандидат больше не может быть исполнителем: остается только группа"() {
		given:
		def ticket = new Ticket(categoryId: 3L)

		when:
		service.route(ticket, NOW)

		then:
		1 * strategy.findAssignee(ticket) >> Optional.of(new RoutingResult(2L, 'Петров Петр', 7L, 'Сеть'))
		1 * userRepository.lockAssignable(2L) >> false
		0 * routingRepository.touchLastAssigned(_, _)
		1 * support.addEvent(ticket, TicketEventType.ROUTING_FAILED, null, null, 'Нет доступных исполнителей', NOW)
		ticket.assigneeId == null
		ticket.groupId == 7L
	}
}
