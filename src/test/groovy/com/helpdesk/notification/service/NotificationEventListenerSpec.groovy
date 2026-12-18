package com.helpdesk.notification.service

import com.helpdesk.common.event.TicketCreatedEvent
import java.time.Instant
import spock.lang.Specification

class NotificationEventListenerSpec extends Specification {

	def service = Mock(NotificationService)
	def listener = new NotificationEventListener(service)

	def "исключение сервиса не пробрасывается"() {
		given:
		def event = new TicketCreatedEvent(10L, 5L, Instant.parse('2026-06-09T09:00:00Z'))

		when:
		listener.onTicketCreated(event)

		then:
		1 * service.ticketCreated(event) >> { throw new IllegalStateException('сбой') }
		noExceptionThrown()
	}
}
