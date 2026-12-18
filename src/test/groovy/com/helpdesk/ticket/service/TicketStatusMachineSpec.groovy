package com.helpdesk.ticket.service

import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketStatus
import com.helpdesk.user.entity.UserRole
import spock.lang.Specification

class TicketStatusMachineSpec extends Specification {

	static final List<UserRole> STAFF = [UserRole.OPERATOR, UserRole.EXECUTOR, UserRole.ADMIN]
	static final List<UserRole> MANAGERS = [UserRole.OPERATOR, UserRole.ADMIN]

	// "из>в": [роли, может ли владелец-заявитель]
	static final Map<String, List> EXPECTED = [
			'NEW>IN_PROGRESS'               : [STAFF, false],
			'NEW>CANCELLED'                 : [MANAGERS, true],
			'IN_PROGRESS>AWAITING_REQUESTER': [STAFF, false],
			'IN_PROGRESS>RESOLVED'          : [STAFF, false],
			'IN_PROGRESS>CANCELLED'         : [MANAGERS, false],
			'AWAITING_REQUESTER>IN_PROGRESS': [STAFF, false],
			'RESOLVED>IN_PROGRESS'          : [MANAGERS, true],
			'RESOLVED>CLOSED'               : [MANAGERS, true]
	]

	def "переход #from -> #to, роль #role, владелец #owner"() {
		given:
		def actor = new TicketActor(1L, role, [] as Set)
		def ticket = new Ticket(status: from, requesterId: owner ? 1L : 2L)
		def rule = EXPECTED["${from}>${to}".toString()]
		def allowed = rule != null && (rule[0].contains(role) || (rule[1] && owner && role == UserRole.REQUESTER))

		expect:
		TicketStatusMachine.isValid(from, to) == (rule != null)
		TicketStatusMachine.allowedTransitions(actor, ticket).contains(to) == allowed

		where:
		[from, to, role, owner] << [TicketStatus.values() as List, TicketStatus.values() as List,
									UserRole.values() as List, [true, false]].combinations()
	}

	def "переходы перечислены в порядке объявления статусов"() {
		given:
		def actor = new TicketActor(1L, UserRole.ADMIN, [] as Set)
		def ticket = new Ticket(status: TicketStatus.IN_PROGRESS, requesterId: 2L)

		expect:
		TicketStatusMachine.allowedTransitions(actor, ticket) ==
				[TicketStatus.AWAITING_REQUESTER, TicketStatus.RESOLVED, TicketStatus.CANCELLED]
	}
}
