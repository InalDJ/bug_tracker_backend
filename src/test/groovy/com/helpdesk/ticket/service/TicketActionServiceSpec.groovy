package com.helpdesk.ticket.service

import com.helpdesk.admin.dto.PriorityMatrixEntry
import com.helpdesk.admin.repository.PriorityMatrixRepository
import com.helpdesk.auth.security.AuthUser
import com.helpdesk.catalog.entity.Category
import com.helpdesk.catalog.repository.CategoryRepository
import com.helpdesk.catalog.repository.ExecutorGroupRepository
import com.helpdesk.common.event.TicketAssignedEvent
import com.helpdesk.common.event.TicketEscalatedEvent
import com.helpdesk.common.event.TicketStatusChangedEvent
import com.helpdesk.common.exception.ApiException
import com.helpdesk.routing.service.RoutingService
import com.helpdesk.sla.service.SlaCalculator
import com.helpdesk.sla.service.SlaDeadlines
import com.helpdesk.ticket.dto.AssignRequest
import com.helpdesk.ticket.dto.ChangeStatusRequest
import com.helpdesk.ticket.dto.ClassificationRequest
import com.helpdesk.ticket.dto.EscalateRequest
import com.helpdesk.ticket.dto.RatingRequest
import com.helpdesk.ticket.entity.ImpactLevel
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketComment
import com.helpdesk.ticket.entity.TicketEvent
import com.helpdesk.ticket.entity.TicketEventType
import com.helpdesk.ticket.entity.TicketPriority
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

class TicketActionServiceSpec extends Specification {

	static final Instant NOW = Instant.parse('2026-06-09T09:00:00Z')

	def ticketRepository = Mock(TicketRepository)
	def commentRepository = Mock(TicketCommentRepository)
	def userRepository = Stub(UserRepository)
	def categoryRepository = Stub(CategoryRepository)
	def groupRepository = Stub(ExecutorGroupRepository)
	def matrixRepository = Stub(PriorityMatrixRepository)
	def slaCalculator = Mock(SlaCalculator)
	def mapper = Stub(TicketMapper)
	def routingService = Mock(RoutingService)
	def clock = Clock.fixed(NOW, ZoneOffset.UTC)

	List<TicketEvent> events = []
	List<TicketStatusHistory> history = []
	List<TicketComment> comments = []

	def eventRepository = Stub(TicketEventRepository) {
		save(_) >> { TicketEvent e -> events << e; e }
	}
	def historyRepository = Stub(TicketStatusHistoryRepository) {
		save(_) >> { TicketStatusHistory h -> history << h; h }
	}
	def support = new TicketSupport(ticketRepository, userRepository, historyRepository, eventRepository, mapper, clock)
	def publisher = Mock(ApplicationEventPublisher)
	def service = new TicketActionService(support, mapper, ticketRepository, commentRepository, userRepository,
			categoryRepository, groupRepository, matrixRepository, slaCalculator, routingService, clock, publisher)

	def requester = new AuthUser(5L, 'ivanov', UserRole.REQUESTER, false)
	def operator = new AuthUser(2L, 'operator', UserRole.OPERATOR, false)
	def admin = new AuthUser(1L, 'boss', UserRole.ADMIN, false)

	def setup() {
		mapper.toDto(*_) >> null
		commentRepository.save(_) >> { TicketComment c -> c.id = 100L; comments << c; c }
	}

	private static Ticket ticket(TicketStatus status, Map extra = [:]) {
		def ticket = new Ticket(id: 10L, status: status, priority: TicketPriority.MEDIUM, requesterId: 5L,
				createdAt: NOW.minusSeconds(7200),
				responseDueAt: NOW.plusSeconds(60), responseWarningAt: NOW.plusSeconds(30),
				resolutionDueAt: NOW.plusSeconds(3600), resolutionWarningAt: NOW.plusSeconds(1800))
		extra.each { key, value -> ticket."$key" = value }
		ticket
	}

	private static User user(long id, UserRole role, boolean active = true) {
		new User(id: id, fullName: 'Пользователь ' + id, role: role, active: active)
	}

	private void found(Ticket ticket) {
		ticketRepository.findById(10L) >> Optional.of(ticket)
	}

	def "смена статуса, порядок проверок: #code"() {
		given:
		found(ticket(from))

		when:
		service.changeStatus(user, 10L, new ChangeStatusRequest(target, comment, null, version))

		then:
		def e = thrown(ApiException)
		e.code == code
		0 * ticketRepository.flush()
		history.empty

		where:
		from                     | user                                             | target                            | comment    | version || code
		TicketStatus.NEW         | new AuthUser(2L, 'o', UserRole.OPERATOR, false)  | null                              | null       | 7L      || 'MALFORMED_REQUEST'
		TicketStatus.NEW         | new AuthUser(6L, 'b', UserRole.REQUESTER, false) | TicketStatus.CLOSED               | null       | 7L      || 'FORBIDDEN'
		TicketStatus.NEW         | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | TicketStatus.CLOSED               | null       | 7L      || 'VERSION_CONFLICT'
		TicketStatus.NEW         | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | TicketStatus.CLOSED               | null       | null    || 'INVALID_STATUS_TRANSITION'
		TicketStatus.NEW         | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | TicketStatus.IN_PROGRESS          | 'a' * 4001 | null    || 'FORBIDDEN'
		TicketStatus.IN_PROGRESS | new AuthUser(2L, 'o', UserRole.OPERATOR, false)  | TicketStatus.RESOLVED             | 'a' * 4001 | null    || 'VALIDATION_FAILED'
		TicketStatus.IN_PROGRESS | new AuthUser(2L, 'o', UserRole.OPERATOR, false)  | TicketStatus.RESOLVED             | null       | null    || 'RESOLUTION_REQUIRED'
		TicketStatus.IN_PROGRESS | new AuthUser(2L, 'o', UserRole.OPERATOR, false)  | TicketStatus.AWAITING_REQUESTER   | '  '       | null    || 'COMMENT_REQUIRED'
		TicketStatus.IN_PROGRESS | new AuthUser(2L, 'o', UserRole.OPERATOR, false)  | TicketStatus.CANCELLED            | null       | null    || 'COMMENT_REQUIRED'
		TicketStatus.RESOLVED    | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | TicketStatus.IN_PROGRESS          | null       | null    || 'COMMENT_REQUIRED'
	}

	def "принятие в работу назначает актора и фиксирует первый ответ"() {
		given:
		def ticket = ticket(TicketStatus.NEW)
		found(ticket)
		def self = user(2L, UserRole.OPERATOR)
		userRepository.findById(2L) >> Optional.of(self)
		userRepository.lockAssignable(_) >> true

		when:
		service.changeStatus(operator, 10L, new ChangeStatusRequest(TicketStatus.IN_PROGRESS, null, null, null))

		then:
		1 * ticketRepository.flush()
		ticket.status == TicketStatus.IN_PROGRESS
		ticket.assigneeId == 2L
		ticket.firstResponseAt == NOW
		ticket.updatedAt == NOW
		self.lastAssignedAt == NOW
		history*.commentId == [null]
		events*.type == [TicketEventType.ASSIGNEE_CHANGED]
		events[0].oldValue == null
		events[0].newValue == 'Пользователь 2'
	}

	def "решение после срока фиксирует просрочку и ставит автозакрытие"() {
		given:
		def ticket = ticket(TicketStatus.IN_PROGRESS, [resolutionDueAt: NOW.minusSeconds(1)])
		found(ticket)

		when:
		service.changeStatus(operator, 10L, new ChangeStatusRequest(TicketStatus.RESOLVED, 'Готово', 'Решение', null))

		then:
		1 * slaCalculator.autoCloseAt(NOW) >> NOW.plusSeconds(500)
		ticket.resolution == 'Решение'
		ticket.resolvedAt == NOW
		ticket.resolutionBreachedAt == NOW.minusSeconds(1)
		ticket.autoCloseAt == NOW.plusSeconds(500)
		comments*.internal == [false]
		history*.commentId == [100L]
	}

	def "подтверждение решения закрывает заявку"() {
		given:
		def ticket = ticket(TicketStatus.RESOLVED, [resolvedAt: NOW.minusSeconds(10), autoCloseAt: NOW])
		found(ticket)

		when:
		service.changeStatus(requester, 10L, new ChangeStatusRequest(TicketStatus.CLOSED, null, null, null))

		then:
		ticket.status == TicketStatus.CLOSED
		ticket.closedAt == NOW
		ticket.autoCloseAt == null
		ticket.firstResponseAt == null
	}

	def "возврат в работу сбрасывает отметку решения"() {
		given:
		def ticket = ticket(TicketStatus.RESOLVED, [resolvedAt: NOW.minusSeconds(10), autoCloseAt: NOW])
		found(ticket)

		when:
		service.changeStatus(requester, 10L, new ChangeStatusRequest(TicketStatus.IN_PROGRESS, 'Не помогло', null, null))

		then:
		ticket.status == TicketStatus.IN_PROGRESS
		ticket.resolvedAt == null
		ticket.autoCloseAt == null
	}

	def "назначение, порядок проверок: #code"() {
		given:
		found(ticket(status))
		groupRepository.findById(_) >> Optional.empty()
		userRepository.findById(9L) >> Optional.of(user(9L, UserRole.ADMIN))

		when:
		service.assign(user, 10L, new AssignRequest(9L, groupId, version))

		then:
		def e = thrown(ApiException)
		e.code == code
		events.empty

		where:
		status                   | user                                             | groupId | version || code
		TicketStatus.CLOSED      | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | 3L      | 7L      || 'TICKET_CLOSED'
		TicketStatus.IN_PROGRESS | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | 3L      | 7L      || 'FORBIDDEN'
		TicketStatus.IN_PROGRESS | new AuthUser(2L, 'o', UserRole.OPERATOR, false)  | 3L      | 7L      || 'VERSION_CONFLICT'
		TicketStatus.IN_PROGRESS | new AuthUser(2L, 'o', UserRole.OPERATOR, false)  | 3L      | null    || 'VALIDATION_FAILED'
		TicketStatus.IN_PROGRESS | new AuthUser(2L, 'o', UserRole.OPERATOR, false)  | null    | null    || 'INVALID_ASSIGNEE'
	}

	def "назначение пишет событие и время назначения"() {
		given:
		def ticket = ticket(TicketStatus.NEW)
		found(ticket)
		def executor = user(9L, UserRole.EXECUTOR)
		userRepository.findById(9L) >> Optional.of(executor)
		userRepository.lockAssignable(_) >> true

		when:
		service.assign(operator, 10L, new AssignRequest(9L, null, null))

		then:
		ticket.assigneeId == 9L
		executor.lastAssignedAt == NOW
		ticket.firstResponseAt == NOW
		events*.type == [TicketEventType.ASSIGNEE_CHANGED]
		events[0].newValue == 'Пользователь 9'
	}

	def "назначение отклоняется, если свежая строка пользователя не годится"() {
		given:
		def ticket = ticket(TicketStatus.NEW)
		found(ticket)
		userRepository.findById(9L) >> Optional.of(user(9L, UserRole.EXECUTOR))
		userRepository.lockAssignable(9L) >> false

		when:
		service.assign(operator, 10L, new AssignRequest(9L, null, null))

		then:
		def e = thrown(ApiException)
		e.code == 'INVALID_ASSIGNEE'
		ticket.assigneeId == null
		events.empty
	}

	def "прежний исполнитель не блокируется"() {
		given:
		def ticket = ticket(TicketStatus.IN_PROGRESS, [assigneeId: 9L])
		found(ticket)
		userRepository.findById(9L) >> Optional.of(user(9L, UserRole.EXECUTOR))
		def locks = 0
		userRepository.lockAssignable(_) >> { locks++; true }

		when:
		service.assign(operator, 10L, new AssignRequest(9L, null, null))

		then:
		locks == 0
		ticket.assigneeId == 9L
	}

	def "принятие в работу без права быть исполнителем меняет только статус"() {
		given:
		def ticket = ticket(TicketStatus.NEW)
		found(ticket)
		userRepository.lockAssignable(2L) >> false

		when:
		service.changeStatus(operator, 10L, new ChangeStatusRequest(TicketStatus.IN_PROGRESS, null, null, null))

		then:
		ticket.status == TicketStatus.IN_PROGRESS
		ticket.assigneeId == null
		events.empty
	}

	def "классификация, порядок проверок: #code #field"() {
		given:
		found(ticket(status))
		categoryRepository.findById(3L) >> Optional.ofNullable(category)

		when:
		service.classify(operator, 10L, new ClassificationRequest(3L, priority, impact, null, null))

		then:
		def e = thrown(ApiException)
		e.code == code
		(e.errors*.field() ?: []) == (field == null ? [] : [field])
		0 * slaCalculator.calculate(*_)

		where:
		status                   | priority            | impact           | category                   || code                | field
		TicketStatus.CLOSED      | TicketPriority.HIGH | ImpactLevel.HIGH | null                       || 'VALIDATION_FAILED' | 'priority'
		TicketStatus.CLOSED      | null                | ImpactLevel.HIGH | null                       || 'VALIDATION_FAILED' | 'urgency'
		TicketStatus.CLOSED      | null                | null             | null                       || 'TICKET_CLOSED'     | null
		TicketStatus.IN_PROGRESS | null                | null             | null                       || 'VALIDATION_FAILED' | 'categoryId'
		TicketStatus.IN_PROGRESS | null                | null             | new Category(active: false) || 'CATEGORY_INACTIVE' | null
	}

	def "классификация: подкатегория, родитель активен #parentActive"() {
		given:
		found(ticket(TicketStatus.IN_PROGRESS))
		categoryRepository.findById(3L) >> Optional.of(new Category(id: 3L, active: true, parentId: 1L))
		categoryRepository.findById(1L) >> Optional.of(new Category(id: 1L, active: parentActive))
		slaCalculator.calculate(*_) >> new SlaDeadlines(NOW.plusSeconds(100), NOW.plusSeconds(50),
				NOW.plusSeconds(200), NOW.plusSeconds(150))
		def code = null

		when:
		try {
			service.classify(operator, 10L, new ClassificationRequest(3L, null, null, null, null))
		} catch (ApiException e) {
			code = e.code
		}

		then:
		code == expected

		where:
		parentActive || expected
		true         || null
		false        || 'CATEGORY_INACTIVE'
	}

	def "классификация по матрице пересчитывает SLA и сбрасывает отметки"() {
		given:
		def ticket = ticket(TicketStatus.IN_PROGRESS, [responseBreachedAt: NOW.minusSeconds(5),
				responseWarnedAt: NOW.minusSeconds(5), resolutionBreachedAt: NOW.minusSeconds(5),
				resolutionWarnedAt: NOW.minusSeconds(5)])
		found(ticket)
		matrixRepository.findAll() >> [new PriorityMatrixEntry(ImpactLevel.HIGH, ImpactLevel.HIGH, TicketPriority.CRITICAL)]
		def deadlines = new SlaDeadlines(NOW.plusSeconds(100), NOW.minusSeconds(1), NOW.plusSeconds(200),
				NOW.plusSeconds(150))

		when:
		service.classify(operator, 10L, new ClassificationRequest(null, null, ImpactLevel.HIGH, ImpactLevel.HIGH, null))

		then:
		1 * slaCalculator.calculate(NOW.minusSeconds(7200), null, TicketPriority.CRITICAL) >> deadlines
		ticket.priority == TicketPriority.CRITICAL
		ticket.impact == ImpactLevel.HIGH
		ticket.responseDueAt == NOW.plusSeconds(100)
		ticket.resolutionDueAt == NOW.plusSeconds(200)
		ticket.responseBreachedAt == null
		ticket.responseWarnedAt == NOW.minusSeconds(5)
		ticket.resolutionBreachedAt == null
		ticket.resolutionWarnedAt == null
		events*.type == [TicketEventType.PRIORITY_CHANGED]
		events[0].oldValue == 'MEDIUM'
		events[0].newValue == 'CRITICAL'
	}

	def "смена категории новой заявки без исполнителя маршрутизирует после пересчета SLA"() {
		given:
		def ticket = ticket(TicketStatus.NEW)
		found(ticket)
		categoryRepository.findById(3L) >> Optional.of(new Category(id: 3L, active: true))
		def deadlines = new SlaDeadlines(NOW.plusSeconds(100), NOW.plusSeconds(50), NOW.plusSeconds(200),
				NOW.plusSeconds(150))

		when:
		service.classify(operator, 10L, new ClassificationRequest(3L, null, null, null, null))

		then:
		1 * slaCalculator.calculate(*_) >> deadlines

		then:
		1 * routingService.route(ticket, NOW)
	}

	def "классификация не маршрутизирует: #title"() {
		given:
		found(ticket(status, extra))
		categoryRepository.findById(3L) >> Optional.of(new Category(id: 3L, active: true))
		slaCalculator.calculate(*_) >> new SlaDeadlines(NOW.plusSeconds(100), NOW.plusSeconds(50),
				NOW.plusSeconds(200), NOW.plusSeconds(150))

		when:
		service.classify(operator, 10L, new ClassificationRequest(3L, priority, null, null, null))

		then:
		0 * routingService.route(_, _)

		where:
		title               | status                   | extra            | priority
		'только приоритет'  | TicketStatus.NEW         | [categoryId: 3L] | TicketPriority.HIGH
		'есть исполнитель'  | TicketStatus.NEW         | [assigneeId: 9L] | null
		'статус не NEW'     | TicketStatus.IN_PROGRESS | [:]              | null
	}

	def "эскалация, порядок проверок: #code"() {
		given:
		found(ticket(TicketStatus.CLOSED))

		when:
		service.escalate(admin, 10L, new EscalateRequest(comment, 7L))

		then:
		def e = thrown(ApiException)
		e.code == code
		comments.empty

		where:
		comment || code
		'  '    || 'VALIDATION_FAILED'
		'Текст' || 'TICKET_CLOSED'
	}

	def "эскалация пишет внутренний комментарий и событие без первого ответа"() {
		given:
		def ticket = ticket(TicketStatus.IN_PROGRESS)
		found(ticket)

		when:
		service.escalate(admin, 10L, new EscalateRequest(' Срочно ', null))

		then:
		comments*.body == [' Срочно ']
		comments*.internal == [true]
		events*.type == [TicketEventType.ESCALATED]
		ticket.status == TicketStatus.IN_PROGRESS
		ticket.firstResponseAt == null
	}

	def "оценка, порядок проверок: #code"() {
		given:
		found(ticket(status, [rating: rating]))

		when:
		service.rate(user, 10L, new RatingRequest(score, null, null))

		then:
		def e = thrown(ApiException)
		e.code == code
		e.status.value() == http
		events.empty

		where:
		status                | rating     | user                                            | score || code                | http
		TicketStatus.RESOLVED | null       | new AuthUser(2L, 'o', UserRole.OPERATOR, false) | 9     || 'FORBIDDEN'         | 403
		TicketStatus.RESOLVED | null       | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | 9    || 'TICKET_NOT_CLOSED' | 422
		TicketStatus.CLOSED   | 4 as Short | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | 9    || 'ALREADY_RATED'     | 409
		TicketStatus.CLOSED   | null       | new AuthUser(5L, 'a', UserRole.REQUESTER, false) | 9    || 'VALIDATION_FAILED' | 400
	}

	def "оценка закрытой заявки"() {
		given:
		def ticket = ticket(TicketStatus.CLOSED)
		found(ticket)

		when:
		service.rate(requester, 10L, new RatingRequest(5, '  ', null))

		then:
		ticket.rating == 5 as Short
		ticket.ratingComment == null
		ticket.ratedAt == NOW
		events*.type == [TicketEventType.RATED]
		events[0].newValue == '5'
	}

	def "смена статуса публикует событие с комментарием перехода"() {
		given:
		found(ticket(TicketStatus.IN_PROGRESS))

		when:
		service.changeStatus(operator, 10L, new ChangeStatusRequest(TicketStatus.RESOLVED, comment, 'Решение', null))

		then:
		1 * publisher.publishEvent(new TicketStatusChangedEvent(10L, 2L, TicketStatus.IN_PROGRESS,
				TicketStatus.RESOLVED, published, NOW))

		where:
		comment  || published
		'Готово' || 'Готово'
		'  '     || null
	}

	def "назначение публикует событие только при изменении: #assigneeId"() {
		given:
		found(ticket(TicketStatus.IN_PROGRESS, [assigneeId: 7L]))
		userRepository.findById(_) >> { Long id -> Optional.of(user(id, UserRole.EXECUTOR)) }
		userRepository.lockAssignable(_) >> true

		when:
		service.assign(operator, 10L, new AssignRequest(assigneeId, null, null))

		then:
		count * publisher.publishEvent(new TicketAssignedEvent(10L, 2L, 7L, null, NOW))

		where:
		assigneeId || count
		9L         || 1
		7L         || 0
	}

	def "классификация публикует назначение, если маршрутизация изменила исполнителя"() {
		given:
		found(ticket(TicketStatus.NEW))
		categoryRepository.findById(3L) >> Optional.of(new Category(id: 3L, active: true))
		slaCalculator.calculate(*_) >> new SlaDeadlines(NOW.plusSeconds(100), NOW.plusSeconds(50),
				NOW.plusSeconds(200), NOW.plusSeconds(150))

		when:
		service.classify(operator, 10L, new ClassificationRequest(3L, null, null, null, null))

		then:
		1 * routingService.route(_, NOW) >> { args ->
			args[0].assigneeId = 9L
			null
		}
		1 * publisher.publishEvent(new TicketAssignedEvent(10L, 2L, null, null, NOW))
	}

	def "классификация без изменения исполнителя и группы событий не публикует"() {
		given:
		found(ticket(TicketStatus.NEW))
		categoryRepository.findById(3L) >> Optional.of(new Category(id: 3L, active: true))
		slaCalculator.calculate(*_) >> new SlaDeadlines(NOW.plusSeconds(100), NOW.plusSeconds(50),
				NOW.plusSeconds(200), NOW.plusSeconds(150))

		when:
		service.classify(operator, 10L, new ClassificationRequest(3L, null, null, null, null))

		then:
		0 * publisher.publishEvent(_)
	}

	def "эскалация публикует причину как есть"() {
		given:
		found(ticket(TicketStatus.IN_PROGRESS))

		when:
		service.escalate(admin, 10L, new EscalateRequest(' Срочно ', null))

		then:
		1 * publisher.publishEvent(new TicketEscalatedEvent(10L, 1L, ' Срочно ', NOW))
	}

	def "оценка и снятие пользователя событий не публикуют"() {
		given:
		def closed = ticket(TicketStatus.CLOSED)
		found(closed)
		ticketRepository.findByAssigneeIdAndStatusNotIn(*_) >> [ticket(TicketStatus.IN_PROGRESS, [assigneeId: 9L])]

		when:
		service.rate(requester, 10L, new RatingRequest(5, null, null))
		service.unassignUser(9L, 'Петров', 1L)

		then:
		0 * publisher.publishEvent(_)
	}

	def "снятие пользователя с незакрытых заявок"() {
		given:
		def ticket = ticket(TicketStatus.IN_PROGRESS, [assigneeId: 9L])

		when:
		service.unassignUser(9L, 'Петров', 1L)

		then:
		1 * ticketRepository.findByAssigneeIdAndStatusNotIn(9L, { it as Set == [TicketStatus.CLOSED, TicketStatus.CANCELLED] as Set }) >> [ticket]
		ticket.assigneeId == null
		ticket.updatedAt == NOW
		ticket.firstResponseAt == null
		events*.actorId == [1L]
		events[0].oldValue == 'Петров'
		events[0].newValue == null
	}
}
