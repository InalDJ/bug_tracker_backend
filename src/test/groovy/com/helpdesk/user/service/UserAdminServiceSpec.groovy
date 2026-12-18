package com.helpdesk.user.service

import com.helpdesk.audit.entity.SecurityEventType
import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.auth.security.AuthUser
import com.helpdesk.catalog.entity.ExecutorGroup
import com.helpdesk.catalog.repository.ExecutorGroupRepository
import com.helpdesk.common.exception.ApiException
import com.helpdesk.ticket.service.TicketActionService
import com.helpdesk.user.dto.UserCreateRequest
import com.helpdesk.user.dto.UserUpdateRequest
import com.helpdesk.user.entity.User
import com.helpdesk.user.entity.UserRole
import com.helpdesk.user.repository.UserRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import spock.lang.Shared
import spock.lang.Specification

class UserAdminServiceSpec extends Specification {

	static final Instant NOW = Instant.parse("2026-03-10T10:00:00Z")

	@Shared
	def encoder = new BCryptPasswordEncoder(4)

	def userRepository = Mock(UserRepository)
	def groupRepository = Mock(ExecutorGroupRepository)
	def events = Mock(SecurityEventService)
	def ticketActions = Mock(TicketActionService)
	def service = new UserAdminService(userRepository, groupRepository, encoder, new TemporaryPasswordGenerator(),
			events, ticketActions, Clock.fixed(NOW, ZoneOffset.UTC))
	def actor = new AuthUser(1L, "boss", UserRole.ADMIN, false)

	private static ExecutorGroup group(long id) {
		def group = new ExecutorGroup()
		group.id = id
		group.name = "Группа " + id
		group
	}

	private static User user(long id, UserRole role, boolean active = true) {
		def user = new User()
		user.id = id
		user.username = "user" + id
		user.fullName = "Пользователь"
		user.email = "user${id}@helpdesk.local"
		user.role = role
		user.active = active
		user.tokenVersion = 1
		user
	}

	private static UserCreateRequest createRequest(UserRole role, String password, List<Long> groupIds) {
		new UserCreateRequest(" petrov ", " Петров Петр ", " petrov@helpdesk.local ", role, password, groupIds)
	}

	private static UserUpdateRequest updateRequest(UserRole role, boolean active, String fullName = "Пользователь") {
		new UserUpdateRequest(fullName, "new@helpdesk.local", role, [], active)
	}

	def "создание с временным паролем"() {
		given:
		groupRepository.findAllById([3L]) >> [group(3)]
		User saved = null

		when:
		def response = service.create(actor, createRequest(UserRole.EXECUTOR, null, [3L, 3L]))

		then:
		1 * userRepository.save(_) >> { User u -> u.id = 10L; saved = u; u }
		1 * events.record(SecurityEventType.USER_CREATED, "boss", 1L, "Создан пользователь petrov (EXECUTOR)")
		response.temporaryPassword().length() == 12
		encoder.matches(response.temporaryPassword(), saved.passwordHash)
		saved.username == "petrov"
		saved.fullName == "Петров Петр"
		saved.email == "petrov@helpdesk.local"
		saved.active
		saved.mustChangePassword
		saved.tokenVersion == 0
		saved.createdAt == NOW
		response.user().groups()*.id() == [3L]
	}

	def "создание с паролем, заданным вручную"() {
		given:
		groupRepository.findAllById([]) >> []
		User saved = null

		when:
		def response = service.create(actor, createRequest(UserRole.REQUESTER, "Manual2026", []))

		then:
		1 * userRepository.save(_) >> { User u -> u.id = 10L; saved = u; u }
		response.temporaryPassword() == null
		encoder.matches("Manual2026", saved.passwordHash)
	}

	def "порядок проверок при создании: #code"() {
		given:
		groupRepository.findAllById([3L]) >> (groupFound ? [group(3)] : [])
		userRepository.existsByUsernameIgnoreCase("petrov") >> usernameTaken
		userRepository.existsByEmailIgnoreCase("petrov@helpdesk.local") >> emailTaken

		when:
		service.create(actor, createRequest(UserRole.REQUESTER, null, [3L]))

		then:
		def e = thrown(ApiException)
		e.status.value() == status
		e.code == code
		e.errors*.field() == [field]
		0 * userRepository.save(_)

		where:
		groupFound | usernameTaken | emailTaken || status | code                  | field
		false      | true          | true       || 400    | "VALIDATION_FAILED"   | "groupIds"
		true       | true          | true       || 409    | "USERNAME_TAKEN"      | "username"
		true       | false         | true       || 409    | "EMAIL_TAKEN"         | "email"
		true       | false         | false      || 422    | "MEMBER_NOT_EXECUTOR" | "groupIds"
	}

	def "нельзя деактивировать себя или сменить себе роль: #field"() {
		given:
		userRepository.findByIdForUpdate(1L) >> Optional.of(user(1, UserRole.ADMIN))
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 1L, updateRequest(role, active))

		then:
		def e = thrown(ApiException)
		e.code == "LAST_ADMIN"
		e.errors*.field() == [field]
		e.message == e.errors[0].message() + "."

		where:
		role              | active || field
		UserRole.ADMIN    | false  || "active"
		UserRole.OPERATOR | true   || "role"
	}

	def "должен остаться активный администратор: #field"() {
		given:
		def target = user(2, UserRole.ADMIN)
		userRepository.findByIdForUpdate(2L) >> Optional.of(target)
		groupRepository.findAllById([]) >> []
		userRepository.lockActiveByRole(UserRole.ADMIN) >> [target]

		when:
		service.update(actor, 2L, updateRequest(role, active))

		then:
		def e = thrown(ApiException)
		e.code == "LAST_ADMIN"
		e.errors*.field() == [field]

		where:
		role              | active || field
		UserRole.OPERATOR | true   || "role"
		UserRole.ADMIN    | false  || "active"
	}

	def "версия токена и текст события: #details"() {
		given:
		def target = user(2, UserRole.OPERATOR, wasActive)
		userRepository.findByIdForUpdate(2L) >> Optional.of(target)
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 2L, updateRequest(role, active, "Новое ФИО"))

		then:
		target.tokenVersion == version
		target.fullName == "Новое ФИО"
		target.updatedAt == NOW
		1 * events.record(SecurityEventType.USER_UPDATED, "boss", 1L, "Пользователь user2: " + details)

		where:
		wasActive | role              | active || version | details
		true      | UserRole.ANALYST  | true   || 2       | "роль OPERATOR -> ANALYST"
		true      | UserRole.OPERATOR | false  || 2       | "деактивирован"
		true      | UserRole.ANALYST  | false  || 2       | "роль OPERATOR -> ANALYST; деактивирован"
		true      | UserRole.OPERATOR | true   || 1       | "изменены данные"
		false     | UserRole.OPERATOR | true   || 1       | "активирован"
	}

	def "изменение с ролью ADMIN и active=true не блокирует администраторов"() {
		given:
		userRepository.findByIdForUpdate(2L) >> Optional.of(user(2, UserRole.ADMIN))
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 2L, updateRequest(UserRole.ADMIN, true))

		then:
		0 * userRepository.lockActiveByRole(_)
	}

	def "смена роли исполнителя на заявителя снимает заявки"() {
		given:
		userRepository.findByIdForUpdate(2L) >> Optional.of(user(2, UserRole.EXECUTOR))
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 2L, updateRequest(UserRole.REQUESTER, true))

		then:
		1 * ticketActions.unassignUser(2L, "Пользователь", 1L)
	}

	def "смена роли исполнителя на оператора не снимает заявки"() {
		given:
		userRepository.findByIdForUpdate(2L) >> Optional.of(user(2, UserRole.EXECUTOR))
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 2L, updateRequest(UserRole.OPERATOR, true))

		then:
		0 * ticketActions.unassignUser(*_)
	}

	def "деактивация вместе со сменой роли снимает заявки один раз"() {
		given:
		userRepository.findByIdForUpdate(2L) >> Optional.of(user(2, UserRole.EXECUTOR))
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 2L, updateRequest(UserRole.REQUESTER, false))

		then:
		1 * ticketActions.unassignUser(2L, "Пользователь", 1L)
	}

	def "деактивация снимает заявки"() {
		given:
		userRepository.findByIdForUpdate(2L) >> Optional.of(user(2, UserRole.OPERATOR))
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 2L, updateRequest(UserRole.OPERATOR, false))

		then:
		1 * ticketActions.unassignUser(2L, "Пользователь", 1L)
	}

	def "переименование и деактивация одним запросом: в событие идет прежнее ФИО"() {
		given:
		def target = user(2, UserRole.OPERATOR)
		target.fullName = "Old"
		userRepository.findByIdForUpdate(2L) >> Optional.of(target)
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 2L, updateRequest(UserRole.OPERATOR, false, "New"))

		then:
		1 * ticketActions.unassignUser(2L, "Old", 1L)
	}

	def "без деактивации заявки не снимаются: был активен #wasActive, стал #active"() {
		given:
		userRepository.findByIdForUpdate(2L) >> Optional.of(user(2, UserRole.OPERATOR, wasActive))
		groupRepository.findAllById([]) >> []

		when:
		service.update(actor, 2L, updateRequest(UserRole.OPERATOR, active))

		then:
		0 * ticketActions.unassignUser(*_)

		where:
		wasActive | active
		true      | true
		false     | false
		false     | true
	}

	def "изменение несуществующего пользователя"() {
		given:
		userRepository.findByIdForUpdate(99L) >> Optional.empty()

		when:
		service.update(actor, 99L, updateRequest(UserRole.OPERATOR, true))

		then:
		def e = thrown(ApiException)
		e.code == "NOT_FOUND"
	}

	def "сброс пароля"() {
		given:
		def target = user(2, UserRole.OPERATOR)
		userRepository.findByIdForUpdate(2L) >> Optional.of(target)

		when:
		def response = service.resetPassword(actor, 2L)

		then:
		encoder.matches(response.temporaryPassword(), target.passwordHash)
		target.mustChangePassword
		target.tokenVersion == 2
		1 * events.record(SecurityEventType.PASSWORD_RESET, "boss", 1L, "Сброшен пароль пользователя user2")
	}
}
