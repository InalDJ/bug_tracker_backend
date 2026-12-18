package com.helpdesk.ticket.service

import com.helpdesk.auth.security.AuthUser
import com.helpdesk.catalog.entity.Category
import com.helpdesk.catalog.repository.CategoryRepository
import com.helpdesk.common.event.TicketCreatedEvent
import com.helpdesk.common.exception.ApiException
import com.helpdesk.routing.service.RoutingService
import com.helpdesk.sla.service.SlaCalculator
import com.helpdesk.sla.service.SlaDeadlines
import com.helpdesk.ticket.dto.TicketCreateRequest
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketPriority
import com.helpdesk.ticket.entity.TicketStatus
import com.helpdesk.ticket.repository.TicketEventRepository
import com.helpdesk.ticket.repository.TicketRepository
import com.helpdesk.ticket.repository.TicketStatusHistoryRepository
import com.helpdesk.user.entity.UserRole
import com.helpdesk.user.repository.UserRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.context.ApplicationEventPublisher
import spock.lang.Specification

class TicketServiceSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')

	def ticketRepository = Mock(TicketRepository)
	def mapper = Mock(TicketMapper)
	def categories = Stub(CategoryRepository)
	def numbers = Mock(TicketNumberGenerator)
	def sla = Mock(SlaCalculator)
	def routing = Mock(RoutingService)
	def clock = Clock.fixed(NOW, ZoneOffset.UTC)
	def support = new TicketSupport(ticketRepository, Stub(UserRepository), Stub(TicketStatusHistoryRepository),
			Stub(TicketEventRepository), mapper, clock)
	def publisher = Mock(ApplicationEventPublisher)
	def service = new TicketService(ticketRepository, support, mapper, categories, numbers, sla, routing, clock,
			ZoneOffset.UTC, publisher)
	def user = new AuthUser(5L, 'ivanov', UserRole.REQUESTER, false)

	private static Category category(boolean active, TicketPriority defaultPriority = null) {
		new Category(id: 3L, name: 'Сеть', active: active, defaultPriority: defaultPriority)
	}

	def "все ошибки создания возвращаются одним ответом в порядке полей"() {
		given:
		categories.findById(3L) >> Optional.empty()

		when:
		service.create(user, new TicketCreateRequest(' ab ', '   ', 3L, null))

		then:
		def e = thrown(ApiException)
		e.code == 'VALIDATION_FAILED'
		e.errors*.field() == ['title', 'description', 'categoryId']
		e.errors*.message() ==
				['Тема: от 3 до 255 символов', 'Опишите проблему (до 2000 символов)', 'Категория не найдена']
		0 * numbers.next(_)
		0 * ticketRepository.save(_)
		0 * routing.route(_, _)
	}

	def "create маршрутизирует сохраненную заявку после save"() {
		given:
		def persisted = new Ticket(id: 10L)
		sla.calculate(*_) >>
				new SlaDeadlines(NOW.plusSeconds(1), NOW.plusSeconds(2), NOW.plusSeconds(3), NOW.plusSeconds(4))

		when:
		service.create(user, new TicketCreateRequest('Тема', 'Описание', null, null))

		then:
		1 * ticketRepository.save(_) >> persisted

		then:
		1 * routing.route(persisted, NOW)

		then:
		1 * ticketRepository.flush()

		then:
		1 * publisher.publishEvent(new TicketCreatedEvent(10L, 5L, NOW))
	}

	def "длина темы считается в кодовых точках: #title -> #fields"() {
		when:
		service.create(user, new TicketCreateRequest(title, '   ', null, null))

		then:
		def e = thrown(ApiException)
		e.code == 'VALIDATION_FAILED'
		e.errors*.field() == fields

		where:
		title            || fields
		'😀a'  || ['title', 'description']
		'😀ab' || ['description']
	}

	def "слишком длинное описание отклоняется"() {
		when:
		service.create(user, new TicketCreateRequest('Тема', 'a' * 2001, null, null))

		then:
		def e = thrown(ApiException)
		e.errors*.field() == ['description']
	}

	def "управляющие символы отклоняются: #field"() {
		when:
		service.create(user, new TicketCreateRequest(title, description, null, null))

		then:
		def e = thrown(ApiException)
		e.errors*.field() == [field]
		e.errors*.message() == ['Недопустимые символы']
		0 * ticketRepository.save(_)

		where:
		title       | description  || field
		'Тема\nдва' | 'Описание'   || 'title'
		'Тема\n'    | 'Описание'   || 'title'
		'Тема'      | 'a\u0000b'   || 'description'
	}

	def "перевод строки в описании допустим"() {
		given:
		sla.calculate(*_) >>
				new SlaDeadlines(NOW.plusSeconds(1), NOW.plusSeconds(2), NOW.plusSeconds(3), NOW.plusSeconds(4))

		when:
		service.create(user, new TicketCreateRequest('Тема', 'строка\nдва', null, null))

		then:
		1 * ticketRepository.save(_) >> { Ticket t -> t }
	}

	def "отключенная категория"() {
		given:
		categories.findById(3L) >> Optional.of(category(false))

		when:
		service.create(user, new TicketCreateRequest('Тема', 'Описание', 3L, null))

		then:
		def e = thrown(ApiException)
		e.code == 'CATEGORY_INACTIVE'
		e.status.value() == 422
		0 * ticketRepository.save(_)
	}

	def "подкатегория отключенной категории недоступна"() {
		given:
		categories.findById(3L) >> Optional.of(new Category(id: 3L, name: 'Сеть', active: true, parentId: 1L))
		categories.findById(1L) >> Optional.of(new Category(id: 1L, name: 'Корень', active: false))

		when:
		service.create(user, new TicketCreateRequest('Тема', 'Описание', 3L, null))

		then:
		def e = thrown(ApiException)
		e.code == 'CATEGORY_INACTIVE'
		0 * ticketRepository.save(_)
	}

	def "приоритет: явный #explicit, по умолчанию категории #byCategory = #result"() {
		given:
		categories.findById(3L) >> Optional.of(category(true, byCategory))
		Ticket saved = null

		when:
		service.create(user, new TicketCreateRequest(' Тема ', ' Описание ', 3L, explicit))

		then:
		1 * numbers.next(NOW) >> '20260609-0001'
		1 * sla.calculate(NOW, 3L, result) >>
				new SlaDeadlines(NOW.plusSeconds(1), NOW.plusSeconds(2), NOW.plusSeconds(3), NOW.plusSeconds(4))
		1 * ticketRepository.save(_) >> { Ticket t -> saved = t; t }
		1 * ticketRepository.flush()
		1 * mapper.toDto(_, _, NOW)
		saved.priority == result
		saved.status == TicketStatus.NEW
		saved.number == '20260609-0001'
		saved.title == 'Тема'
		saved.description == ' Описание '
		saved.requesterId == 5L
		saved.assigneeId == null
		saved.groupId == null
		saved.createdAt == NOW
		saved.updatedAt == NOW
		saved.responseDueAt == NOW.plusSeconds(1)
		saved.responseWarningAt == NOW.plusSeconds(2)
		saved.resolutionDueAt == NOW.plusSeconds(3)
		saved.resolutionWarningAt == NOW.plusSeconds(4)

		where:
		explicit           | byCategory          || result
		TicketPriority.LOW | TicketPriority.HIGH || TicketPriority.LOW
		null               | TicketPriority.HIGH || TicketPriority.HIGH
		null               | null                || TicketPriority.MEDIUM
	}
}
