package com.helpdesk.notification.service

import com.helpdesk.audit.entity.SecurityEventType
import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.auth.security.AuthUser
import com.helpdesk.common.exception.ApiException
import com.helpdesk.notification.dto.TemplateUpdateRequest
import com.helpdesk.notification.entity.NotificationTemplate
import com.helpdesk.notification.entity.NotificationType
import com.helpdesk.notification.repository.NotificationTemplateRepository
import com.helpdesk.user.entity.UserRole
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import spock.lang.Specification

class NotificationTemplateServiceSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')
	static final String CODE = 'TICKET_RESOLVED_REQUESTER'

	def repository = Mock(NotificationTemplateRepository)
	def securityEvents = Mock(SecurityEventService)
	def service = new NotificationTemplateService(repository, securityEvents, Clock.fixed(NOW, ZoneOffset.UTC))
	def actor = new AuthUser(1L, 'admin', UserRole.ADMIN, false)

	def "список в порядке перечисления, неизвестные коды пропускаются"() {
		given:
		repository.findAll() >> [template('SLA_WARNING'), template('UNKNOWN'), template('TICKET_CREATED_REQUESTER')]

		expect:
		service.list()*.code() == [NotificationType.TICKET_CREATED_REQUESTER, NotificationType.SLA_WARNING]
	}

	def "неизвестный код #code - 404 раньше проверки полей"() {
		given:
		repository.findById(_) >> Optional.empty()

		when:
		service.update(actor, code, new TemplateUpdateRequest(null, null, null))

		then:
		def e = thrown(ApiException)
		e.code == 'NOT_FOUND'

		where:
		code << ['NOPE', CODE]
	}

	def "все ошибки полей одним 400 раньше проверки переменных"() {
		given:
		repository.findById(CODE) >> Optional.of(template(CODE))

		when:
		service.update(actor, CODE, new TemplateUpdateRequest('   ', 'x'.repeat(10001), null))

		then:
		def e = thrown(ApiException)
		e.code == 'VALIDATION_FAILED'
		e.errors*.field() == ['subject', 'body', 'enabled']
		e.errors*.message() == ['Тема: от 1 до 255 символов', 'Текст: от 1 до 10000 символов', 'Укажите статус']
	}

	def "неизвестные переменные - 422 по полям"() {
		given:
		repository.findById(CODE) >> Optional.of(template(CODE))

		when:
		service.preview(CODE, new TemplateUpdateRequest('{{a}} {{title}}', '{{b}} {{c}} {{b}}', true))

		then:
		def e = thrown(ApiException)
		e.code == 'UNKNOWN_TEMPLATE_VARIABLE'
		e.message == 'Шаблон содержит неизвестные переменные.'
		e.errors*.field() == ['subject', 'body']
		e.errors*.message() == ['Неизвестные переменные: {{a}}', 'Неизвестные переменные: {{b}}, {{c}}']
	}

	def "сохранение обрезает тему, не меняет текст и пишет событие"() {
		given:
		def template = template(CODE)
		repository.findById(CODE) >> Optional.of(template)

		when:
		def result = service.update(actor, CODE, new TemplateUpdateRequest(' {{title}} ', ' {{resolution}} ', false))

		then:
		1 * securityEvents.record(SecurityEventType.SETTINGS_CHANGED, 'admin', 1L, 'Изменен шаблон ' + CODE)
		result.subject() == '{{title}}'
		result.body() == ' {{resolution}} '
		!result.enabled()
		result.updatedAt() == NOW
		template.updatedBy == 1L
	}

	def "предпросмотр подставляет примерные значения"() {
		given:
		repository.findById(CODE) >> Optional.of(template(CODE))

		when:
		def result = service.preview(CODE, new TemplateUpdateRequest('{{ticketNumber}}', '{{recipientName}}', true))

		then:
		result.subject() == '20260610-0042'
		result.body() == 'Иван Петров'
	}

	private static NotificationTemplate template(String code) {
		new NotificationTemplate(code: code, name: 'Имя', subject: 'Тема', body: 'Текст', enabled: true)
	}
}
