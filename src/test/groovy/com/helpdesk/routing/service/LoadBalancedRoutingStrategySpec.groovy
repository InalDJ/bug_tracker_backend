package com.helpdesk.routing.service

import com.helpdesk.admin.service.SettingsService
import com.helpdesk.catalog.entity.Category
import com.helpdesk.catalog.entity.ExecutorGroup
import com.helpdesk.catalog.repository.CategoryRepository
import com.helpdesk.catalog.repository.ExecutorGroupRepository
import com.helpdesk.routing.repository.RoutingCandidate
import com.helpdesk.routing.repository.RoutingRepository
import com.helpdesk.ticket.entity.Ticket
import java.time.Instant
import spock.lang.Specification

class LoadBalancedRoutingStrategySpec extends Specification {

	static final Instant EARLY = Instant.parse('2026-06-08T09:00:00Z')
	static final Instant LATE = Instant.parse('2026-06-09T09:00:00Z')

	def routingRepository = Mock(RoutingRepository)
	def categoryRepository = Stub(CategoryRepository)
	def groupRepository = Stub(ExecutorGroupRepository)
	def settings = Stub(SettingsService)
	def strategy = new LoadBalancedRoutingStrategy(routingRepository, categoryRepository, groupRepository, settings)

	def setup() {
		settings.maxAssignmentsPerExecutor() >> 10
		groupRepository.findById(7L) >> Optional.of(new ExecutorGroup(name: 'Сеть'))
	}

	private static RoutingCandidate candidate(long id, Instant lastAssignedAt = null) {
		new RoutingCandidate(id, 'Исполнитель ' + id, lastAssignedAt, 7L)
	}

	def "исполнитель из групп категории, имя группы из репозитория"() {
		when:
		def result = strategy.findAssignee(new Ticket(categoryId: 3L)).get()

		then:
		1 * routingRepository.groupIdsForCategory(3L) >> [7L]
		1 * routingRepository.lockCandidates([7L]) >> [candidate(2L)]
		1 * routingRepository.activeLoad([2L]) >> [:]
		result == new RoutingResult(2L, 'Исполнитель 2', 7L, 'Сеть')
	}

	def "подкатегория без групп берет группы родителя"() {
		given:
		categoryRepository.findById(3L) >> Optional.of(new Category(id: 3L, parentId: 1L))

		when:
		def result = strategy.findAssignee(new Ticket(categoryId: 3L))

		then:
		1 * routingRepository.groupIdsForCategory(3L) >> []
		1 * routingRepository.groupIdsForCategory(1L) >> [7L]
		1 * routingRepository.lockCandidates([7L]) >> [candidate(2L)]
		1 * routingRepository.activeLoad([2L]) >> [:]
		result.get().assigneeId() == 2L
	}

	def "групп нет нигде"() {
		given:
		categoryRepository.findById(3L) >> Optional.of(new Category(id: 3L, parentId: 1L))

		when:
		def result = strategy.findAssignee(new Ticket(categoryId: 3L))

		then:
		1 * routingRepository.groupIdsForCategory(3L) >> []
		1 * routingRepository.groupIdsForCategory(1L) >> []
		0 * routingRepository.lockCandidates(_)
		result.empty
	}

	def "кандидатов нет"() {
		when:
		def result = strategy.findAssignee(new Ticket(categoryId: 3L))

		then:
		1 * routingRepository.groupIdsForCategory(3L) >> [7L]
		1 * routingRepository.lockCandidates([7L]) >> []
		0 * routingRepository.activeLoad(_)
		result.empty
	}

	def "выбор: #title"() {
		expect:
		LoadBalancedRoutingStrategy.choose(candidates, load, 3).map { it.id() }.orElse(null) == expected

		where:
		title                          | candidates                                    | load                   || expected
		'минимум нагрузки'             | [candidate(1L), candidate(2L)]                | [(1L): 2L, (2L): 1L]   || 2L
		'без назначений раньше'        | [candidate(1L, EARLY), candidate(2L)]         | [:]                    || 2L
		'давнее назначение раньше'     | [candidate(1L, LATE), candidate(2L, EARLY)]   | [:]                    || 2L
		'полное равенство - меньший id' | [candidate(2L, EARLY), candidate(1L, EARLY)] | [:]                    || 1L
		'все на пороге'                | [candidate(1L), candidate(2L)]                | [(1L): 3L, (2L): 4L]   || null
		'нет в нагрузке - ноль'        | [candidate(1L), candidate(2L)]                | [(1L): 1L]             || 2L
	}
}
