package com.helpdesk.notification.service

import com.helpdesk.auth.security.AuthUser
import com.helpdesk.common.exception.ApiException
import com.helpdesk.notification.entity.Notification
import com.helpdesk.notification.entity.NotificationType
import com.helpdesk.notification.repository.NotificationRepository
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.repository.TicketRepository
import com.helpdesk.user.entity.UserRole
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import spock.lang.Specification

class InAppNotificationServiceSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')

	def repository = Mock(NotificationRepository)
	def ticketRepository = Mock(TicketRepository)
	def service = new InAppNotificationService(repository, ticketRepository, Clock.fixed(NOW, ZoneOffset.UTC))
	def user = new AuthUser(5L, 'user', UserRole.REQUESTER, false)

	def "список подставляет номера заявок одним запросом"() {
		given:
		def page = PageRequest.of(0, 20)
		repository.findByUserId(5L, page) >> new PageImpl([notification(1L, 10L), notification(2L, null)], page, 2)

		when:
		def result = service.list(user, false, page)

		then:
		1 * ticketRepository.findAllById([10L]) >> [new Ticket(id: 10L, number: '20260609-0001')]
		result.content*.ticketNumber == ['20260609-0001', null]
	}

	def "только непрочитанные"() {
		given:
		def page = PageRequest.of(0, 20)
		ticketRepository.findAllById(_) >> []

		when:
		service.list(user, true, page)

		then:
		1 * repository.findByUserIdAndReadAtIsNull(5L, page) >> new PageImpl([])
		0 * repository.findByUserId(*_)
	}

	def "чужое или отсутствующее уведомление - 404"() {
		given:
		repository.markRead(1L, 5L, NOW) >> 0
		repository.existsByIdAndUserId(1L, 5L) >> false

		when:
		service.read(user, 1L)

		then:
		def e = thrown(ApiException)
		e.code == 'NOT_FOUND'
	}

	def "повторное прочтение проходит без ошибки"() {
		given:
		repository.markRead(1L, 5L, NOW) >> 0
		repository.existsByIdAndUserId(1L, 5L) >> true

		when:
		service.read(user, 1L)

		then:
		noExceptionThrown()
	}

	def "прочитать все"() {
		when:
		service.readAll(user)

		then:
		1 * repository.markAllRead(5L, NOW)
	}

	private static Notification notification(Long id, Long ticketId) {
		new Notification(id: id, userId: 5L, ticketId: ticketId, type: NotificationType.SLA_WARNING, title: 'Тема',
				body: 'Текст', createdAt: NOW)
	}
}
