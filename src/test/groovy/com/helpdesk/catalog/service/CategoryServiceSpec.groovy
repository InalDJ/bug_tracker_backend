package com.helpdesk.catalog.service

import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.auth.security.AuthUser
import com.helpdesk.catalog.dto.CategoryUpsertRequest
import com.helpdesk.catalog.entity.Category
import com.helpdesk.catalog.repository.CategoryRepository
import com.helpdesk.catalog.repository.ExecutorGroupRepository
import com.helpdesk.common.exception.ApiException
import com.helpdesk.user.entity.UserRole
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import spock.lang.Specification

class CategoryServiceSpec extends Specification {

	CategoryRepository categoryRepository = Mock()
	ExecutorGroupRepository groupRepository = Stub()
	SecurityEventService securityEventService = Mock()
	Clock clock = Clock.fixed(Instant.parse('2026-06-08T09:00:00Z'), ZoneOffset.UTC)
	CategoryService service = new CategoryService(categoryRepository, groupRepository, securityEventService, clock)
	AuthUser actor = new AuthUser(7L, 'admin', UserRole.ADMIN, false)

	def "дерево: наследование SLA, скрытие неактивных и порядок по имени"() {
		given:
		categoryRepository.findAll() >> [
				category(1, 'Сеть', null, 120, 480),
				category(2, 'Принтеры', 1, null, null),
				category(3, 'Доступ', 1, null, null),
				category(4, 'Архив', null, 240, 1440, false),
				category(5, 'Старое', 4, null, null)
		]

		when:
		def visible = service.tree(false)
		def all = service.tree(true)

		then:
		visible*.name() == ['Сеть']
		visible[0].children()*.name() == ['Доступ', 'Принтеры']
		visible[0].children()[0].effectiveSlaResponseMinutes() == 120
		visible[0].children()[0].effectiveSlaResolutionMinutes() == 480
		visible[0].children()[0].slaResponseMinutes() == null
		all*.name() == ['Архив', 'Сеть']
		all[0].children()*.name() == ['Старое']
	}

	def "проверка нормативов: #errors"() {
		given:
		categoryRepository.findById(1L) >> Optional.of(category(1, 'Сеть', null, 120, 480))

		when:
		service.create(actor, request(parentId, response, resolution))

		then:
		def e = thrown(ApiException)
		e.errors*.field() == fields
		e.errors*.message() == errors
		0 * categoryRepository.save(_)

		where:
		parentId | response | resolution || fields                                        | errors
		null     | null     | null       || ['slaResponseMinutes', 'slaResolutionMinutes'] | ['Укажите норматив', 'Укажите норматив']
		1L       | 60       | null       || ['slaResolutionMinutes']                      | ['Укажите оба норматива или наследуйте оба']
		null     | 600      | 500        || ['slaResolutionMinutes']                      | ['Норматив решения не меньше норматива реакции']
	}

	def "родитель - подкатегория"() {
		given:
		categoryRepository.findById(2L) >> Optional.of(category(2, 'Принтеры', 1, null, null))
		categoryRepository.findByParentId(2L) >> []

		when:
		service.create(actor, request(2L, null, null))

		then:
		def e = thrown(ApiException)
		e.code == 'CATEGORY_DEPTH_EXCEEDED'
		e.errors*.field() == ['parentId']
	}

	def "категория не может быть родителем самой себе"() {
		given:
		categoryRepository.findById(1L) >> Optional.of(category(1, 'Сеть', null, 120, 480))
		categoryRepository.findByParentId(1L) >> []

		when:
		service.update(actor, 1L, request(1L, null, null))

		then:
		def e = thrown(ApiException)
		e.code == 'CATEGORY_DEPTH_EXCEEDED'
	}

	def "категория с подкатегориями не становится подкатегорией"() {
		given:
		categoryRepository.findById(1L) >> Optional.of(category(1, 'Сеть', null, 120, 480))
		categoryRepository.findById(4L) >> Optional.of(category(4, 'Архив', null, 240, 1440))
		categoryRepository.existsByParentId(1L) >> true
		categoryRepository.findByParentId(4L) >> []

		when:
		service.update(actor, 1L, request(4L, null, null))

		then:
		def e = thrown(ApiException)
		e.code == 'CATEGORY_DEPTH_EXCEEDED'
	}

	def "занятое название"() {
		given:
		categoryRepository.findByParentIdIsNull() >> [category(7, 'ЛИЦЕНЗИИ', null, 120, 480)]

		when:
		service.create(actor, new CategoryUpsertRequest(' Лицензии ', null, 60, 120, null, true))

		then:
		def e = thrown(ApiException)
		e.status.value() == 409
		e.code == 'CATEGORY_NAME_TAKEN'
		0 * categoryRepository.save(_)
	}

	def "при изменении своё название не считается занятым"() {
		given:
		def own = category(7, 'Новая', null, 120, 480)
		categoryRepository.findById(7L) >> Optional.of(own)
		categoryRepository.findByParentIdIsNull() >> [own]
		categoryRepository.findAll() >> [own]

		when:
		service.update(actor, 7L, request(null, 60, 120))

		then:
		1 * categoryRepository.save(own)
	}

	private static CategoryUpsertRequest request(Long parentId, Integer response, Integer resolution) {
		new CategoryUpsertRequest(' Новая ', parentId, response, resolution, null, true)
	}

	private static Category category(long id, String name, Integer parentId, Integer response, Integer resolution,
			boolean active = true) {
		new Category(id: id, name: name, parentId: parentId?.longValue(), slaResponseMinutes: response,
				slaResolutionMinutes: resolution, active: active)
	}
}
