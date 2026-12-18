package com.helpdesk.notification.service

import com.helpdesk.audit.entity.SecurityEventType
import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.auth.security.AuthUser
import com.helpdesk.common.exception.ApiException
import com.helpdesk.notification.repository.EmailOutboxRepository
import com.helpdesk.user.entity.UserRole
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.jdbc.core.JdbcTemplate
import spock.lang.Specification

class EmailOutboxAdminServiceSpec extends Specification {

	def repository = Mock(EmailOutboxRepository)
	def jdbc = Mock(JdbcTemplate)
	def securityEvents = Mock(SecurityEventService)
	def service = new EmailOutboxAdminService(repository, jdbc, securityEvents,
			Clock.fixed(Instant.parse('2026-06-09T09:00:00Z'), ZoneOffset.UTC))
	def actor = new AuthUser(1L, 'admin', UserRole.ADMIN, false)

	def "повтор несуществующего или не ошибочного письма: #code"() {
		given:
		jdbc.update(*_) >> 0
		repository.existsById(7L) >> exists

		when:
		service.retry(actor, 7L)

		then:
		def e = thrown(ApiException)
		e.code == code
		0 * securityEvents.record(*_)

		where:
		exists | code
		false  | 'NOT_FOUND'
		true   | 'EMAIL_NOT_FAILED'
	}

	def "успешный повтор пишет событие безопасности"() {
		given:
		jdbc.update(*_) >> 1

		when:
		service.retry(actor, 7L)

		then:
		1 * securityEvents.record(SecurityEventType.SETTINGS_CHANGED, 'admin', 1L, 'Повторная отправка письма 7')
	}
}
