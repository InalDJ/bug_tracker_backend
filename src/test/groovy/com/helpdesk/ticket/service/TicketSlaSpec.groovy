package com.helpdesk.ticket.service

import com.helpdesk.ticket.dto.SlaState
import com.helpdesk.ticket.dto.SlaTarget
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketStatus
import java.time.Instant
import spock.lang.Specification

class TicketSlaSpec extends Specification {

	static final Instant RESPONSE_WARNING = Instant.parse('2026-06-09T10:00:00Z')
	static final Instant RESPONSE_DUE = Instant.parse('2026-06-09T11:00:00Z')
	static final Instant RESOLUTION_WARNING = Instant.parse('2026-06-09T14:00:00Z')
	static final Instant RESOLUTION_DUE = Instant.parse('2026-06-09T15:00:00Z')
	static final Instant ANSWERED = Instant.parse('2026-06-09T09:00:00Z')

	private static Ticket ticket(TicketStatus status, Instant firstResponseAt) {
		new Ticket(status: status, firstResponseAt: firstResponseAt,
				responseWarningAt: RESPONSE_WARNING, responseDueAt: RESPONSE_DUE,
				resolutionWarningAt: RESOLUTION_WARNING, resolutionDueAt: RESOLUTION_DUE)
	}

	def "состояние #state: статус #status, первый ответ #answered, время #now"() {
		expect:
		TicketSla.state(ticket(status, answered), Instant.parse(now)) == state

		where:
		status                          | answered | now                    || state
		TicketStatus.NEW                | null     | '2026-06-09T09:59:59Z' || SlaState.OK
		TicketStatus.NEW                | null     | '2026-06-09T10:00:00Z' || SlaState.WARNING
		TicketStatus.NEW                | null     | '2026-06-09T11:00:00Z' || SlaState.BREACHED
		TicketStatus.IN_PROGRESS        | ANSWERED | '2026-06-09T12:00:00Z' || SlaState.OK
		TicketStatus.IN_PROGRESS        | ANSWERED | '2026-06-09T14:00:00Z' || SlaState.WARNING
		TicketStatus.AWAITING_REQUESTER | ANSWERED | '2026-06-09T15:00:00Z' || SlaState.BREACHED
		TicketStatus.RESOLVED           | ANSWERED | '2026-06-09T16:00:00Z' || SlaState.MET
		TicketStatus.CLOSED             | ANSWERED | '2026-06-09T16:00:00Z' || SlaState.MET
		TicketStatus.CANCELLED          | null     | '2026-06-09T16:00:00Z' || SlaState.NOT_APPLICABLE
	}

	def "сохраненная отметка нарушения действует и после решения, отмененная заявка не оценивается"() {
		given:
		def t = ticket(status, ANSWERED)
		t.resolutionBreachedAt = RESOLUTION_DUE

		expect:
		TicketSla.state(t, ANSWERED) == state

		where:
		status                 || state
		TicketStatus.RESOLVED  || SlaState.BREACHED
		TicketStatus.CANCELLED || SlaState.NOT_APPLICABLE
	}

	def "цель SLA: статус #status, первый ответ #answered"() {
		when:
		def brief = TicketSla.brief(ticket(status, answered), ANSWERED)

		then:
		brief.activeTarget() == target
		brief.activeDueAt() == dueAt

		where:
		status                   | answered || target               | dueAt
		TicketStatus.NEW         | null     || SlaTarget.RESPONSE   | RESPONSE_DUE
		TicketStatus.IN_PROGRESS | ANSWERED || SlaTarget.RESOLUTION | RESOLUTION_DUE
		TicketStatus.RESOLVED    | ANSWERED || null                 | null
		TicketStatus.CANCELLED   | null     || null                 | null
	}

	def "отметки нарушения вычисляются при чтении: статус #status, первый ответ #answered"() {
		when:
		def info = TicketSla.info(ticket(status, answered), RESOLUTION_DUE)

		then:
		info.responseBreachedAt() == response
		info.resolutionBreachedAt() == resolution
		info.firstResponseAt() == answered

		where:
		status                   | answered || response     | resolution
		TicketStatus.NEW         | null     || RESPONSE_DUE | RESOLUTION_DUE
		TicketStatus.IN_PROGRESS | ANSWERED || null         | RESOLUTION_DUE
		TicketStatus.RESOLVED    | null     || null         | null
	}

	def "сохраненная отметка не заменяется вычисленной"() {
		given:
		def t = ticket(TicketStatus.NEW, null)
		t.responseBreachedAt = ANSWERED

		expect:
		TicketSla.responseBreachedAt(t, RESOLUTION_DUE) == ANSWERED
	}
}
