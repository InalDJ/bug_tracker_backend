package com.helpdesk.notification.service

import com.helpdesk.common.event.CommentAddedEvent
import com.helpdesk.common.event.SlaBreachedEvent
import com.helpdesk.common.event.SlaDigestEvent
import com.helpdesk.common.event.SlaDigestItem
import com.helpdesk.common.event.SlaWarningEvent
import com.helpdesk.common.event.TicketAssignedEvent
import com.helpdesk.common.event.TicketCreatedEvent
import com.helpdesk.common.event.TicketEscalatedEvent
import com.helpdesk.common.event.TicketStatusChangedEvent
import com.helpdesk.notification.entity.EmailOutbox
import com.helpdesk.notification.entity.EmailStatus
import com.helpdesk.notification.entity.Notification
import com.helpdesk.notification.entity.NotificationTemplate
import com.helpdesk.notification.entity.NotificationType
import com.helpdesk.notification.repository.EmailOutboxRepository
import com.helpdesk.notification.repository.NotificationRepository
import com.helpdesk.notification.repository.NotificationTemplateRepository
import com.helpdesk.ticket.dto.SlaTarget
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketStatus
import com.helpdesk.ticket.repository.TicketRepository
import com.helpdesk.user.entity.User
import com.helpdesk.user.entity.UserRole
import com.helpdesk.user.repository.UserRepository
import java.time.Instant
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import spock.lang.Specification

class NotificationServiceSpec extends Specification {

	static final Instant AT = Instant.parse('2026-06-09T09:00:00Z')

	/** 1, 8 - администраторы (8 неактивен); 2, 3 - операторы; 4 - неактивный оператор; 5 - заявитель; 6, 7 - исполнители; 9 - аналитик. */
	Map<Long, User> users = [
			user(1L, UserRole.ADMIN), user(2L, UserRole.OPERATOR), user(3L, UserRole.OPERATOR),
			user(4L, UserRole.OPERATOR, false), user(5L, UserRole.REQUESTER), user(6L, UserRole.EXECUTOR),
			user(7L, UserRole.EXECUTOR), user(8L, UserRole.ADMIN, false), user(9L, UserRole.ANALYST)
	].collectEntries { [(it.id): it] }
	Map<Long, List<Long>> groups = [40L: [6L, 7L]]
	Ticket ticket = ticket(10L, '20260609-0001', 'Принтер')
	List<Ticket> digestTickets = []

	Set<NotificationType> disabled = [] as Set
	Set<NotificationType> missing = [] as Set
	String subjectTemplate = '{{recipientName}}|{{status}}|{{comment}}'
	String bodyTemplate = '{{ticketsList}}{{comment}}'

	List<Notification> inApp = []
	List<EmailOutbox> mails = []

	def ticketRepository = Stub(TicketRepository) {
		findById(10L) >> { Optional.of(ticket) }
		findAllById(_) >> { digestTickets }
	}
	def userRepository = Stub(UserRepository) {
		findById(_) >> { Long id -> Optional.ofNullable(users[id]) }
		// неактивные тоже возвращаются: их отсеивает сам сервис
		findByRoleAndActiveTrueOrderByIdAsc(_) >> { UserRole role -> users.values().findAll { it.role == role } as List }
		findActiveExecutorsByGroupId(_) >> { Long id -> (groups[id] ?: []).collect { users[it] } }
	}
	def templateRepository = Stub(NotificationTemplateRepository) {
		findById(_) >> { String code ->
			def type = NotificationType.valueOf(code)
			missing.contains(type) ? Optional.empty() : Optional.of(new NotificationTemplate(code: code,
					subject: subjectTemplate, body: bodyTemplate, enabled: !disabled.contains(type)))
		}
	}
	def notificationRepository = Stub(NotificationRepository) {
		save(_) >> { Notification n -> inApp << n; n }
	}
	def outboxRepository = Stub(EmailOutboxRepository) {
		save(_) >> { EmailOutbox e -> mails << e; e }
	}
	def jdbc = Mock(NamedParameterJdbcTemplate)
	def values = Stub(NotificationValues) {
		forTicket(_) >> { [recipientName: '', status: 'Текущий', comment: '', ticketsList: ''] }
		empty() >> { [recipientName: '', status: '', comment: '', ticketsList: ''] }
		format(_) >> { Instant value -> value.toString() }
	}
	def service = new NotificationService(ticketRepository, userRepository, templateRepository, notificationRepository,
			outboxRepository, jdbc, values)

	private static User user(long id, UserRole role, boolean active = true) {
		new User(id: id, fullName: 'Пользователь ' + id, email: "u${id}@example.local".toString(), role: role,
				active: active)
	}

	private static Ticket ticket(long id, String number, String title) {
		new Ticket(id: id, number: number, title: title, status: TicketStatus.IN_PROGRESS, requesterId: 5L,
				responseDueAt: AT.plusSeconds(100), resolutionDueAt: AT.plusSeconds(200))
	}

	private List<Long> inAppOf(NotificationType type) {
		inApp.findAll { it.type == type }*.userId
	}

	private List<Long> mailOf(NotificationType type) {
		mails.findAll { it.templateCode == type.name() }*.recipientUserId
	}

	def "создание: заявитель-инициатор получает только письмо, операторы и исполнитель - оба канала"() {
		given:
		ticket.assigneeId = 6L
		ticket.groupId = 40L

		when:
		service.ticketCreated(new TicketCreatedEvent(10L, 5L, AT))

		then:
		mailOf(NotificationType.TICKET_CREATED_REQUESTER) == [5L]
		inAppOf(NotificationType.TICKET_CREATED_REQUESTER) == []
		mailOf(NotificationType.TICKET_CREATED_OPERATOR) == [2L, 3L]
		inAppOf(NotificationType.TICKET_CREATED_OPERATOR) == [2L, 3L]
		mailOf(NotificationType.TICKET_ASSIGNED_EXECUTOR) == [6L]
		inAppOf(NotificationType.TICKET_ASSIGNED_EXECUTOR) == [6L]
		with(mails[0]) {
			recipientEmail == 'u5@example.local'
			ticketId == 10L
			status == EmailStatus.PENDING
			attempts == 0
			nextAttemptAt == AT
			createdAt == AT
		}
		inApp.every { it.ticketId == 10L && it.createdAt == AT }
	}

	def "создание: инициатор-оператор исключается; назначение: группа #groupId -> #expected"() {
		given:
		ticket.groupId = groupId

		when:
		service.ticketCreated(new TicketCreatedEvent(10L, 2L, AT))

		then:
		mailOf(NotificationType.TICKET_CREATED_OPERATOR) == [3L]
		mailOf(NotificationType.TICKET_ASSIGNED_EXECUTOR) == expected

		where:
		groupId || expected
		40L     || [6L, 7L]
		null    || []
	}

	def "назначение: #title"() {
		given:
		ticket.assigneeId = assigneeId
		ticket.groupId = groupId

		when:
		service.ticketAssigned(new TicketAssignedEvent(10L, actorId, prevAssigneeId, prevGroupId, AT))

		then:
		mailOf(NotificationType.TICKET_ASSIGNED_EXECUTOR) == expected
		inAppOf(NotificationType.TICKET_ASSIGNED_EXECUTOR) == expected

		where:
		title                       | assigneeId | groupId | prevAssigneeId | prevGroupId | actorId || expected
		'новый исполнитель'         | 6L         | 40L     | 7L             | 40L         | 2L      || [6L]
		'сменилась только группа'   | 6L         | 40L     | 6L             | null        | 2L      || []
		'только группа'             | null       | 40L     | 6L             | null        | 2L      || [6L, 7L]
		'исполнитель снят'          | null       | 40L     | 6L             | 40L         | 2L      || []
		'инициатор исключен'        | 6L         | null    | null           | null        | 6L      || []
	}

	def "смена статуса на #to: #type"() {
		when:
		service.statusChanged(new TicketStatusChangedEvent(10L, 2L, TicketStatus.IN_PROGRESS, to, comment, AT))

		then:
		mailOf(type) == [5L]
		inAppOf(type) == [5L]
		mails.size() == 1
		mails[0].subject == subject
		mails[0].nextAttemptAt == AT.plusSeconds(delay)
		mails[0].createdAt == AT
		inApp[0].createdAt == AT
		1 * jdbc.update({ it.startsWith('DELETE FROM email_outbox') }, [ticketId: 10L, userId: 5L])

		where:
		to                              | comment  || type                                             | delay | subject
		TicketStatus.RESOLVED           | null     || NotificationType.TICKET_RESOLVED_REQUESTER       | 0     | 'Пользователь 5|Решена|'
		TicketStatus.CLOSED             | null     || NotificationType.TICKET_CLOSED_REQUESTER         | 0     | 'Пользователь 5|Закрыта|'
		TicketStatus.AWAITING_REQUESTER | 'Вопрос' || NotificationType.TICKET_STATUS_CHANGED_REQUESTER | 60    | 'Пользователь 5|Ожидание|Вопрос'
		TicketStatus.CANCELLED          | null     || NotificationType.TICKET_STATUS_CHANGED_REQUESTER | 60    | 'Пользователь 5|Отменена|'
	}

	def "возврат в работу заявителем уведомляет исполнителя и операторов"() {
		given:
		ticket.assigneeId = 6L

		when:
		service.statusChanged(new TicketStatusChangedEvent(10L, 5L, TicketStatus.RESOLVED, TicketStatus.IN_PROGRESS,
				'Не помогло', AT))

		then:
		mailOf(NotificationType.TICKET_STATUS_CHANGED_REQUESTER) == []
		mailOf(NotificationType.TICKET_REOPENED_STAFF) == [2L, 3L, 6L]
		inAppOf(NotificationType.TICKET_REOPENED_STAFF) == [2L, 3L, 6L]
		mails.every { it.subject.endsWith('|В работе|Не помогло') && it.nextAttemptAt == AT }
		0 * jdbc._
	}

	def "комментарий: автор #actorId, исполнитель #assigneeId -> #type #expected"() {
		given:
		ticket.assigneeId = assigneeId

		when:
		service.commentAdded(new CommentAddedEvent(10L, actorId, 'Текст', AT))

		then:
		mailOf(type) == expected
		inAppOf(type) == expected
		mails.size() == expected.size()
		mails.every { it.body == 'Текст' }
		0 * jdbc._

		where:
		actorId | assigneeId || type                                      | expected
		5L      | 6L         || NotificationType.TICKET_COMMENT_STAFF     | [6L]
		5L      | null       || NotificationType.TICKET_COMMENT_STAFF     | [2L, 3L]
		2L      | 6L         || NotificationType.TICKET_COMMENT_REQUESTER | [5L]
	}

	def "эскалация: сотрудники без инициатора, заявитель и аналитик исключаются"() {
		given:
		ticket.assigneeId = assigneeId
		ticket.groupId = 40L

		when:
		service.ticketEscalated(new TicketEscalatedEvent(10L, 1L, 'Срочно', AT))

		then:
		mailOf(NotificationType.TICKET_ESCALATED) == expected
		inAppOf(NotificationType.TICKET_ESCALATED) == expected
		mails.every { it.body == 'Срочно' }

		where:
		assigneeId || expected
		null       || [2L, 3L, 6L, 7L]
		7L         || [2L, 3L, 7L]
		5L         || [2L, 3L]
		9L         || [2L, 3L]
		1L         || [2L, 3L]
	}

	def "SLA_WARNING: исполнитель #assigneeId"() {
		given:
		ticket.assigneeId = assigneeId

		when:
		service.slaWarning(new SlaWarningEvent(10L, AT))

		then:
		mailOf(NotificationType.SLA_WARNING) == email
		inAppOf(NotificationType.SLA_WARNING) == app

		where:
		assigneeId || email    | app
		6L         || [6L]     | [1L, 6L]
		null       || [2L, 3L] | [1L, 2L, 3L]
	}

	def "SLA_BREACHED: исполнитель #assigneeId и активные администраторы"() {
		given:
		ticket.assigneeId = assigneeId

		when:
		service.slaBreached(new SlaBreachedEvent(10L, AT))

		then:
		mailOf(NotificationType.SLA_BREACHED) == expected
		inAppOf(NotificationType.SLA_BREACHED) == expected

		where:
		assigneeId || expected
		6L         || [1L, 6L]
		null       || [1L]
	}

	def "сводка: строка на заявку по номеру, нарушение важнее, без заявки"() {
		given:
		digestTickets = [ticket(12L, '20260609-0003', 'Третья'), ticket(11L, '20260609-0002', 'Вторая'),
				ticket(10L, '20260609-0001', 'Первая')]
		def items = [new SlaDigestItem(10L, SlaTarget.RESOLUTION, false), new SlaDigestItem(10L, SlaTarget.RESPONSE, false),
				new SlaDigestItem(11L, SlaTarget.RESPONSE, false), new SlaDigestItem(11L, SlaTarget.RESOLUTION, true),
				new SlaDigestItem(12L, SlaTarget.RESOLUTION, true), new SlaDigestItem(12L, SlaTarget.RESPONSE, true)]
		bodyTemplate = '{{ticketsList}}'

		when:
		service.slaDigest(new SlaDigestEvent(items, AT))

		then:
		mailOf(NotificationType.SLA_DIGEST_OPERATOR) == [2L, 3L]
		inAppOf(NotificationType.SLA_DIGEST_OPERATOR) == [2L, 3L]
		mails.every { it.ticketId == null }
		inApp.every { it.ticketId == null }
		mails[0].body == ["- 20260609-0001 «Первая»: ответить до ${AT.plusSeconds(100)} (под угрозой)",
				"- 20260609-0002 «Вторая»: решить до ${AT.plusSeconds(200)} (нарушен)",
				"- 20260609-0003 «Третья»: ответить до ${AT.plusSeconds(100)} (нарушен)"].join('\n')
		0 * jdbc._
	}

	def "#title шаблон: ничего не создается"() {
		given:
		(title == 'отключенный' ? disabled : missing) << NotificationType.TICKET_RESOLVED_REQUESTER

		when:
		service.statusChanged(new TicketStatusChangedEvent(10L, 2L, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED,
				null, AT))

		then:
		mails.empty
		inApp.empty
		0 * jdbc._

		where:
		title << ['отключенный', 'отсутствующий']
	}

	def "неактивный получатель пропускается"() {
		given:
		users[5L].active = false

		when:
		service.commentAdded(new CommentAddedEvent(10L, 2L, 'Текст', AT))

		then:
		mails.empty
		inApp.empty
	}

	def "тема и in-app текст усекаются по кодовым точкам, тело письма - нет"() {
		given:
		subjectTemplate = '{{comment}}'
		bodyTemplate = '{{comment}}'
		def text = '😀' * 1200

		when:
		service.commentAdded(new CommentAddedEvent(10L, 2L, text, AT))

		then:
		inApp[0].title == '😀' * 255
		inApp[0].body == '😀' * 1000
		mails[0].subject == '😀' * 255
		mails[0].body == text
	}

	def "перевод строки не попадает в тему письма"() {
		given:
		subjectTemplate = '{{comment}}'
		bodyTemplate = '{{comment}}'

		when:
		service.commentAdded(new CommentAddedEvent(10L, 2L, 'a\r\nb', AT))

		then:
		mails[0].subject == 'a  b'
		inApp[0].title == 'a  b'
		mails[0].body == 'a\r\nb'
	}

	def "неизвестная переменная шаблона - ошибка"() {
		given:
		bodyTemplate = '{{bogus}}'

		when:
		service.commentAdded(new CommentAddedEvent(10L, 2L, 'Текст', AT))

		then:
		thrown(IllegalStateException)
		mails.empty
		inApp.empty
	}
}
