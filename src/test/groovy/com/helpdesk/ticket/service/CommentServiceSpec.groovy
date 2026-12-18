package com.helpdesk.ticket.service

import com.helpdesk.attachment.dto.AttachmentDto
import com.helpdesk.auth.security.AuthUser
import com.helpdesk.catalog.repository.CategoryRepository
import com.helpdesk.catalog.repository.ExecutorGroupRepository
import com.helpdesk.common.event.CommentAddedEvent
import com.helpdesk.common.exception.ApiException
import com.helpdesk.ticket.dto.CommentCreateRequest
import com.helpdesk.ticket.dto.CommentDto
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketComment
import com.helpdesk.ticket.entity.TicketStatus
import com.helpdesk.ticket.entity.TicketStatusHistory
import com.helpdesk.ticket.repository.TicketCommentRepository
import com.helpdesk.ticket.repository.TicketEventRepository
import com.helpdesk.ticket.repository.TicketRepository
import com.helpdesk.ticket.repository.TicketStatusHistoryRepository
import com.helpdesk.user.entity.User
import com.helpdesk.user.entity.UserRole
import com.helpdesk.user.repository.UserRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.context.ApplicationEventPublisher
import spock.lang.Specification

class CommentServiceSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')

	def ticketRepository = Mock(TicketRepository)
	def commentRepository = Mock(TicketCommentRepository)
	def historyRepository = Mock(TicketStatusHistoryRepository)
	def eventRepository = Stub(TicketEventRepository)
	def mapper = Stub(TicketMapper)
	def clock = Clock.fixed(NOW, ZoneOffset.UTC)
	def support = new TicketSupport(ticketRepository, Stub(UserRepository), historyRepository, eventRepository,
			mapper, clock)
	def publisher = Mock(ApplicationEventPublisher)
	def service = new CommentService(support, ticketRepository, commentRepository, historyRepository,
			eventRepository, mapper, clock, publisher)

	def owner = new AuthUser(5L, 'ivanov', UserRole.REQUESTER, false)
	def stranger = new AuthUser(6L, 'petrov', UserRole.REQUESTER, false)
	def operator = new AuthUser(2L, 'operator', UserRole.OPERATOR, false)

	def setup() {
		mapper.toComments(_, _, _) >> [new CommentDto(1L, 10L, null, 'Текст', false, NOW, [])]
	}

	def "вложения комментариев попадают в CommentDto"() {
		given:
		def ticket = ticket(TicketStatus.IN_PROGRESS)
		ticketRepository.findById(10L) >> Optional.of(ticket)
		commentRepository.findByTicketIdOrderByCreatedAtAscIdAsc(10L) >>
				[new TicketComment(id: 1L, ticketId: 10L, authorId: 5L, body: 'Текст')]
		def attachment = new AttachmentDto(3L, 10L, 1L, 'a.txt', 'text/plain', 1L, false, null, NOW, true)
		def author = Stub(User) {
			getId() >> 5L
			getFullName() >> 'Иванов'
			getRole() >> UserRole.REQUESTER
		}
		def userRepository = Stub(UserRepository) {
			findAllById(_) >> [author]
		}
		CommentAttachments attachments = { t, a, ids -> [(1L): [attachment]] }
		def realMapper = new TicketMapper(userRepository, Stub(CategoryRepository), Stub(ExecutorGroupRepository),
				commentRepository, attachments)
		def realService = new CommentService(support, ticketRepository, commentRepository, historyRepository,
				eventRepository, realMapper, clock, publisher)

		expect:
		realService.list(owner, 10L)[0].attachments() == [attachment]
	}

	private static Ticket ticket(TicketStatus status, long requesterId = 5L) {
		new Ticket(id: 10L, status: status, requesterId: requesterId,
				responseDueAt: NOW.minusSeconds(60), resolutionDueAt: NOW.plusSeconds(3600))
	}

	def "проверки идут по порядку: #code"() {
		given:
		ticketRepository.findById(10L) >> Optional.ofNullable(found)

		when:
		service.add(user, 10L, new CommentCreateRequest(body, internal))

		then:
		def e = thrown(ApiException)
		e.code == code
		e.message == detail
		0 * commentRepository.save(_)

		where:
		found                             | user                                             | body       | internal || code                | detail
		null                              | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | ''         | null     || 'NOT_FOUND'         | 'Заявка не найдена.'
		ticket(TicketStatus.CLOSED)       | new AuthUser(6L, 'b', UserRole.REQUESTER, false) | ''         | null     || 'FORBIDDEN'         | 'Недостаточно прав.'
		ticket(TicketStatus.CLOSED)       | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | ''         | null     || 'MALFORMED_REQUEST' | 'Некорректный запрос.'
		ticket(TicketStatus.CLOSED)       | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | '  '       | true     || 'VALIDATION_FAILED' | 'Проверьте введенные данные.'
		ticket(TicketStatus.CLOSED)       | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | 'a' * 4001 | true     || 'VALIDATION_FAILED' | 'Проверьте введенные данные.'
		ticket(TicketStatus.CLOSED)       | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | 'Текст'    | true     || 'TICKET_CLOSED'     | 'Заявка закрыта.'
		ticket(TicketStatus.IN_PROGRESS) | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | 'Текст'    | true     || 'FORBIDDEN'         | 'Недостаточно прав.'
	}

	def "управляющие символы в комментарии отклоняются: #message"() {
		given:
		ticketRepository.findById(10L) >> Optional.of(ticket(TicketStatus.IN_PROGRESS))

		when:
		service.add(owner, 10L, new CommentCreateRequest(body, false))

		then:
		def e = thrown(ApiException)
		e.errors*.field() == ['body']
		e.errors*.message() == [message]
		0 * commentRepository.save(_)

		where:
		body       || message
		'\u0000'   || 'Введите текст'
		'a\u0000b' || 'Недопустимые символы'
	}

	def "ответ заявителя возвращает заявку в работу"() {
		given:
		def ticket = ticket(TicketStatus.AWAITING_REQUESTER)
		ticketRepository.findById(10L) >> Optional.of(ticket)
		TicketStatusHistory history = null
		TicketComment comment = null

		when:
		service.add(owner, 10L, new CommentCreateRequest(' Ответ ', false))

		then:
		1 * commentRepository.save(_) >> { TicketComment c -> comment = c; c }
		1 * historyRepository.save(_) >> { TicketStatusHistory h -> history = h; h }
		1 * ticketRepository.flush()
		1 * publisher.publishEvent(new CommentAddedEvent(10L, 5L, ' Ответ ', NOW))
		0 * publisher._
		comment.body == ' Ответ '
		comment.authorId == 5L
		ticket.status == TicketStatus.IN_PROGRESS
		ticket.updatedAt == NOW
		ticket.firstResponseAt == null
		history.fromStatus == TicketStatus.AWAITING_REQUESTER
		history.toStatus == TicketStatus.IN_PROGRESS
		history.changedBy == 5L
		history.commentId == null
	}

	def "комментарий сотрудника фиксирует первый ответ и просрочку"() {
		given:
		def ticket = ticket(TicketStatus.AWAITING_REQUESTER)
		ticketRepository.findById(10L) >> Optional.of(ticket)

		when:
		service.add(operator, 10L, new CommentCreateRequest('Текст', false))

		then:
		1 * commentRepository.save(_) >> { TicketComment c -> c }
		0 * historyRepository.save(_)
		ticket.status == TicketStatus.AWAITING_REQUESTER
		ticket.firstResponseAt == NOW
		ticket.responseBreachedAt == NOW.minusSeconds(60)
	}

	def "без автовозврата для внутреннего комментария"() {
		given:
		def ticket = ticket(TicketStatus.AWAITING_REQUESTER)
		ticketRepository.findById(10L) >> Optional.of(ticket)

		when:
		service.add(operator, 10L, new CommentCreateRequest('Текст', true))

		then:
		1 * commentRepository.save(_) >> { TicketComment c -> c }
		0 * historyRepository.save(_)
		0 * publisher.publishEvent(_)
		ticket.status == TicketStatus.AWAITING_REQUESTER
	}

	def "без автовозврата для не-владельца"() {
		given: "оператор - автор заявки, но не владелец в роли заявителя"
		def ticket = ticket(TicketStatus.AWAITING_REQUESTER, 2L)
		ticketRepository.findById(10L) >> Optional.of(ticket)

		when:
		service.add(operator, 10L, new CommentCreateRequest('Текст', false))

		then:
		1 * commentRepository.save(_) >> { TicketComment c -> c }
		0 * historyRepository.save(_)
		ticket.status == TicketStatus.AWAITING_REQUESTER
	}
}
