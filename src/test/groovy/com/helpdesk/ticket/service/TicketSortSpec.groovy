package com.helpdesk.ticket.service

import com.helpdesk.common.exception.ApiException
import com.helpdesk.user.entity.UserRole
import org.springframework.data.domain.Sort
import spock.lang.Specification

class TicketSortSpec extends Specification {

	private static List<String> orders(Sort sort) {
		sort.toList().collect { "${it.property} ${it.direction}".toString() }
	}

	def "сортировка по умолчанию для #role не зависит от направления"() {
		expect:
		orders(TicketSort.resolve(null, dir, role)) == expected

		where:
		role               | dir    || expected
		UserRole.OPERATOR  | null   || ['priority DESC', 'createdAt ASC', 'id ASC']
		UserRole.EXECUTOR  | 'asc'  || ['priority DESC', 'createdAt ASC', 'id ASC']
		UserRole.ADMIN     | 'desc' || ['priority DESC', 'createdAt ASC', 'id ASC']
		UserRole.REQUESTER | 'asc'  || ['createdAt DESC', 'id ASC']
	}

	def "сортировка по полю #field #dir"() {
		expect:
		orders(TicketSort.resolve(field, dir, UserRole.OPERATOR)) == expected

		where:
		field             | dir    || expected
		'createdAt'       | null   || ['createdAt ASC', 'id ASC']
		'priority'        | 'desc' || ['priority DESC', 'id ASC']
		'status'          | 'asc'  || ['status ASC', 'id ASC']
		'updatedAt'       | 'desc' || ['updatedAt DESC', 'id ASC']
		'resolutionDueAt' | null   || ['resolutionDueAt ASC', 'id ASC']
		'id'              | 'desc' || ['id DESC']
	}

	def "ошибка #code для sortBy=#field и sortDir=#dir"() {
		when:
		TicketSort.resolve(field, dir, UserRole.OPERATOR)

		then:
		def e = thrown(ApiException)
		e.code == code

		where:
		field   | dir  || code
		'title' | null || 'INVALID_SORT_FIELD'
		'title' | 'up' || 'MALFORMED_REQUEST'
		null    | 'up' || 'MALFORMED_REQUEST'
	}
}
