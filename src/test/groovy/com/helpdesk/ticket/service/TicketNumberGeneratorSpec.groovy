package com.helpdesk.ticket.service

import java.time.LocalDate
import spock.lang.Specification

class TicketNumberGeneratorSpec extends Specification {

	def "номер для значения #value: #number"() {
		expect:
		TicketNumberGenerator.format(LocalDate.of(2026, 6, 9), value) == number

		where:
		value || number
		7     || '20260609-0007'
		12345 || '20260609-12345'
	}
}
