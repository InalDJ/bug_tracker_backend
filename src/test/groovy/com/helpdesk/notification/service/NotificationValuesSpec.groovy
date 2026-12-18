package com.helpdesk.notification.service

import com.helpdesk.catalog.entity.ExecutorGroup
import com.helpdesk.catalog.repository.ExecutorGroupRepository
import com.helpdesk.ticket.entity.Ticket
import com.helpdesk.ticket.entity.TicketPriority
import com.helpdesk.ticket.entity.TicketStatus
import com.helpdesk.ticket.service.TicketMapper
import com.helpdesk.user.entity.User
import com.helpdesk.user.repository.UserRepository
import java.time.Instant
import java.time.ZoneId
import spock.lang.Specification

class NotificationValuesSpec extends Specification {

	def users = Stub(UserRepository) {
		findById(5L) >> Optional.of(new User(id: 5L, fullName: 'Иван Петров'))
		findById(7L) >> Optional.of(new User(id: 7L, fullName: 'Сергей Морозов'))
	}
	def groups = Stub(ExecutorGroupRepository) {
		findById(4L) >> Optional.of(new ExecutorGroup(id: 4L, name: 'Сеть'))
	}
	def mapper = Stub(TicketMapper) {
		categoryPath(3L) >> 'Родитель / Имя'
		categoryPath(null) >> null
	}
	def values = new NotificationValues(users, groups, mapper, 'http://localhost:4200/', ZoneId.of('Europe/Moscow'))

	private static Ticket ticket(Map extra = [:]) {
		def ticket = new Ticket(id: 42L, number: '20260610-0042', title: 'Принтер', status: TicketStatus.IN_PROGRESS,
				priority: TicketPriority.HIGH, requesterId: 5L,
				createdAt: Instant.parse('2026-06-10T06:15:00Z'),
				responseDueAt: Instant.parse('2026-06-10T10:15:00Z'),
				resolutionDueAt: Instant.parse('2026-06-10T22:30:00Z'))
		extra.each { key, value -> ticket."$key" = value }
		ticket
	}

	def "пустой APP_BASE_URL - ошибка старта"() {
		when:
		new NotificationValues(users, groups, mapper, '', ZoneId.of('Europe/Moscow'))

		then:
		thrown(IllegalStateException)
	}

	def "значения заявки: даты в зоне, подписи, ссылка"() {
		when:
		def result = values.forTicket(ticket([categoryId: 3L, assigneeId: 7L, groupId: 4L, resolution: 'Готово']))

		then:
		result.keySet() == TemplateVariables.EMPTY_KEYS as Set
		result.ticketNumber == '20260610-0042'
		result.title == 'Принтер'
		result.requesterName == 'Иван Петров'
		result.createdAt == '10.06.2026 09:15'
		result.responseDueAt == '10.06.2026 13:15'
		result.resolutionDueAt == '11.06.2026 01:30'
		result.category == 'Родитель / Имя'
		result.priority == 'Высокий'
		result.status == 'В работе'
		result.assigneeName == 'Сергей Морозов'
		result.groupName == 'Сеть'
		result.resolution == 'Готово'
		result.ticketUrl == 'http://localhost:4200/tickets/42'
		result.recipientName == ''
		result.comment == ''
		result.ticketsList == ''
	}

	def "пустые значения"() {
		when:
		def result = values.forTicket(ticket())

		then:
		result.category == 'Без категории'
		result.assigneeName == 'Не назначен'
		result.groupName == '-'
		result.resolution == ''
	}

	def "результат маршрутизации: #expected"() {
		expect:
		values.forTicket(ticket([categoryId: categoryId, groupId: groupId, assigneeId: assigneeId])).routingResult == expected

		where:
		categoryId | groupId | assigneeId || expected
		3L         | 4L      | 7L         || 'назначено группе «Сеть», исполнитель Сергей Морозов'
		3L         | 4L      | null       || 'назначено группе «Сеть», исполнитель не найден'
		null       | null    | null       || 'не выполнена: нет категории'
		3L         | null    | null       || 'не выполнена: нет подходящих исполнителей'
	}

	def "пустой набор содержит все ключи"() {
		expect:
		values.empty().keySet() == TemplateVariables.EMPTY_KEYS as Set
		values.empty().values().every { it == '' }
	}
}
