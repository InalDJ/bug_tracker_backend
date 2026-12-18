package com.helpdesk.notification.service

import com.helpdesk.notification.entity.EmailStatus
import com.helpdesk.notification.repository.EmailOutboxStore
import com.helpdesk.notification.repository.EmailOutboxStore.OutboxMessage
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.mail.javamail.JavaMailSenderImpl
import spock.lang.Specification

class EmailOutboxSenderSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')
	static final String FROM = 'helpdesk@helpdesk.local'

	def store = Mock(EmailOutboxStore)
	def greenMail = new GreenMail(ServerSetupTest.SMTP.dynamicPort())
	def mailSender = new JavaMailSenderImpl()

	def setup() {
		greenMail.start()
		mailSender.host = '127.0.0.1'
		mailSender.port = greenMail.smtp.port
		mailSender.defaultEncoding = 'UTF-8'
		mailSender.javaMailProperties.setProperty('mail.smtp.connectiontimeout', '2000')
		mailSender.javaMailProperties.setProperty('mail.smtp.timeout', '2000')
	}

	def cleanup() {
		greenMail.stop()
	}

	def "письмо с кириллицей доходит и отмечается отправленным"() {
		given:
		store.claimDue(NOW, 50, NOW.plus(Duration.ofMinutes(10))) >> [message(1L, 0)]

		when:
		sender(true).sendDue()

		then:
		1 * store.markSent(1L, NOW)
		0 * store.markFailed(*_)
		greenMail.waitForIncomingEmail(5000, 1)
		def received = greenMail.receivedMessages[0]
		received.subject == 'Заявка решена'
		(received.content as String).trim() == 'Проверьте, пожалуйста, решение.'
		received.from[0].toString() == FROM
		received.contentType.toUpperCase().contains('CHARSET=UTF-8')
	}

	def "SMTP недоступен: попытка учитывается, остальные письма возвращаются"() {
		given:
		store.claimDue(*_) >> [message(1L, 0), message(2L, 0)]
		greenMail.stop()

		when:
		sender(true).sendDue()

		then:
		1 * store.markFailed(1L, 1, EmailStatus.PENDING, _, NOW.plus(Duration.ofMinutes(2)))
		1 * store.release([2L], NOW)
		0 * store.markFailed(2L, _, _, _, _)
		0 * store.markSent(*_)
	}

	def "после #attempts попыток: статус #status, пауза #minutes мин"() {
		given:
		store.claimDue(*_) >> [message(1L, attempts)]
		greenMail.stop()

		when:
		sender(true).sendDue()

		then:
		1 * store.markFailed(1L, attempts + 1, status, _, NOW.plus(Duration.ofMinutes(minutes)))

		where:
		attempts | status              | minutes
		4        | EmailStatus.PENDING | 32
		5        | EmailStatus.PENDING | 60
		9        | EmailStatus.FAILED  | 60
	}

	def "отправка выключена: хранилище не вызывается"() {
		when:
		sender(false).sendDue()

		then:
		0 * store._
	}

	private EmailOutboxSender sender(boolean enabled) {
		new EmailOutboxSender(store, mailSender, Clock.fixed(NOW, ZoneOffset.UTC), enabled, FROM)
	}

	private static OutboxMessage message(long id, int attempts) {
		new OutboxMessage(id, 'user@helpdesk.local', 'Заявка решена', 'Проверьте, пожалуйста, решение.', attempts)
	}
}
