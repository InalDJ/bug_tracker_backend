package com.helpdesk.ticket.service

import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketStatus
import com.helpdesk.user.entity.UserRole
import spock.lang.Specification

class TicketAccessPolicySpec extends Specification {

	def "canSee: роль #role, заявитель #requesterId, исполнитель #assigneeId, группа #groupId"() {
		given:
		def actor = new TicketActor(1L, role, [10L] as Set)
		def ticket = new Ticket(requesterId: requesterId, assigneeId: assigneeId, groupId: groupId)

		expect:
		TicketAccessPolicy.canSee(actor, ticket) == visible

		where:
		role               | requesterId | assigneeId | groupId || visible
		UserRole.REQUESTER | 1L          | null       | null    || true
		UserRole.REQUESTER | 2L          | 1L         | 10L     || false
		UserRole.OPERATOR  | 2L          | null       | null    || true
		UserRole.ADMIN     | 2L          | null       | null    || true
		UserRole.EXECUTOR  | 1L          | null       | null    || true
		UserRole.EXECUTOR  | 2L          | 1L         | null    || true
		UserRole.EXECUTOR  | 2L          | null       | 10L     || true
		UserRole.EXECUTOR  | 2L          | 3L         | 11L     || false
		UserRole.EXECUTOR  | 2L          | null       | null    || false
		UserRole.ANALYST   | 1L          | 1L         | 10L     || false
	}

	def "у заявки в статусе #status нет доступных действий (#role)"() {
		given:
		def actor = new TicketActor(1L, role, [] as Set)
		def ticket = new Ticket(status: status, requesterId: 2L)

		when:
		def permissions = TicketAccessPolicy.permissions(actor, ticket)

		then:
		!permissions.canComment()
		!permissions.canCommentInternal()
		!permissions.canAssign()
		!permissions.canClassify()
		!permissions.canRate()
		!permissions.canAttach()
		!permissions.canEscalate()

		where:
		[status, role] << [[TicketStatus.CLOSED, TicketStatus.CANCELLED], UserRole.values() as List].combinations()
	}

	def "удаление вложения: роль #role, статус #status, автор загрузки #uploaderId"() {
		given:
		def actor = new TicketActor(1L, role, [] as Set)
		def ticket = new Ticket(status: status)

		expect:
		TicketAccessPolicy.canDeleteAttachment(actor, ticket, uploaderId) == canDelete

		where:
		role               | status                   | uploaderId || canDelete
		UserRole.REQUESTER | TicketStatus.IN_PROGRESS | 1L         || true
		UserRole.OPERATOR  | TicketStatus.IN_PROGRESS | 2L         || false
		UserRole.ADMIN     | TicketStatus.IN_PROGRESS | 2L         || true
		UserRole.ADMIN     | TicketStatus.CLOSED      | 1L         || false
	}

	def "оценка: роль #role, статус #status, заявитель #requesterId, оценка #rating"() {
		given:
		def actor = new TicketActor(1L, role, [] as Set)
		def ticket = new Ticket(status: status, requesterId: requesterId, rating: rating as Short)

		expect:
		TicketAccessPolicy.permissions(actor, ticket).canRate() == canRate

		where:
		role               | status                | requesterId | rating || canRate
		UserRole.REQUESTER | TicketStatus.CLOSED   | 1L          | null   || true
		UserRole.REQUESTER | TicketStatus.CLOSED   | 1L          | 5      || false
		UserRole.REQUESTER | TicketStatus.CLOSED   | 2L          | null   || false
		UserRole.REQUESTER | TicketStatus.RESOLVED | 1L          | null   || false
		UserRole.ADMIN     | TicketStatus.CLOSED   | 1L          | null   || false
	}
}
