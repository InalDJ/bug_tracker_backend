package com.helpdesk.auth.service

import com.helpdesk.audit.entity.SecurityEventType
import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.auth.dto.ChangePasswordRequest
import com.helpdesk.auth.dto.LoginRequest
import com.helpdesk.auth.security.AuthUser
import com.helpdesk.common.exception.ApiException
import com.helpdesk.common.exception.TooManyAttemptsException
import com.helpdesk.user.entity.User
import com.helpdesk.user.entity.UserRole
import com.helpdesk.user.repository.UserRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import spock.lang.Shared
import spock.lang.Specification

class AuthServiceSpec extends Specification {

	static final Instant NOW = Instant.parse("2026-03-10T10:00:00Z")

	@Shared
	def encoder = new BCryptPasswordEncoder(4)

	def clock = Clock.fixed(NOW, ZoneOffset.UTC)
	def userRepository = Mock(UserRepository)
	def events = Mock(SecurityEventService)
	def jwtService = new JwtService("test-secret-0123456789-0123456789", 3_600_000, clock)
	def service = new AuthService(userRepository, encoder, jwtService, new LoginAttemptService(events, clock), events, clock)

	def setup() {
		events.tryLockLoginAttempts(_) >> true
	}

	private User user(boolean active = true) {
		def user = new User()
		user.id = 7L
		user.username = "ivanov"
		user.passwordHash = encoder.encode("Secret2026")
		user.fullName = "Иванов Иван"
		user.email = "ivanov@helpdesk.local"
		user.role = UserRole.REQUESTER
		user.active = active
		user.mustChangePassword = true
		user.tokenVersion = 2
		user
	}

	def "успешный вход выдает токен и обновляет lastLoginAt"() {
		given:
		def user = user()
		events.loginFailuresSince("Ivanov", NOW.minus(Duration.ofMinutes(15))) >> []
		userRepository.findByUsernameIgnoreCase("Ivanov") >> Optional.of(user)

		when:
		def response = service.login(new LoginRequest("  Ivanov ", "Secret2026"))

		then:
		response.tokenType() == "Bearer"
		response.expiresAt() == NOW.plusSeconds(3600)
		response.user().username() == "ivanov"
		jwtService.parse(response.accessToken()).version() == 2
		user.lastLoginAt == NOW
		1 * events.record(SecurityEventType.LOGIN_SUCCESS, "ivanov", 7L, null)
	}

	def "отказ во входе: #title"() {
		given:
		events.loginFailuresSince(_, _) >> []
		userRepository.findByUsernameIgnoreCase("ivanov") >> Optional.ofNullable(exists ? user(active) : null)

		when:
		service.login(new LoginRequest("ivanov", password))

		then:
		def e = thrown(ApiException)
		e.status.value() == 401
		e.code == "INVALID_CREDENTIALS"
		1 * events.record(SecurityEventType.LOGIN_FAILURE, "ivanov", userId, details)

		where:
		title              | exists | active | password     || userId | details
		"неверный пароль"  | true   | true   | "Wrong2026"  || 7L     | "Неверный логин или пароль"
		"неизвестный логин" | false | true   | "Secret2026" || null   | "Неверный логин или пароль"
		"учетка отключена" | true   | false  | "Secret2026" || 7L     | "Учетная запись отключена"
	}

	def "после пяти неудач вход заблокирован, пароль не проверяется"() {
		given:
		def oldest = NOW.minusSeconds(600).plusMillis(500)
		events.loginFailuresSince(_, _) >> [oldest] + (1..4).collect { NOW.minusSeconds(60) }

		when:
		service.login(new LoginRequest("ivanov", "Secret2026"))

		then:
		def e = thrown(TooManyAttemptsException)
		e.retryAfterSeconds == 301
		1 * events.record(SecurityEventType.LOGIN_LOCKED, "ivanov", null, "Превышено число попыток входа")
		0 * userRepository._
	}

	def "параллельная попытка того же логина отклоняется без записи в журнал"() {
		when:
		service.login(new LoginRequest("ivanov", "Secret2026"))

		then:
		1 * events.tryLockLoginAttempts("ivanov") >> false
		def e = thrown(TooManyAttemptsException)
		e.retryAfterSeconds == 1
		0 * userRepository._
		0 * events.record(*_)
	}

	def "после четырех неудач вход проходит"() {
		given:
		events.loginFailuresSince(_, _) >> (1..4).collect { NOW.minusSeconds(60) }
		userRepository.findByUsernameIgnoreCase("ivanov") >> Optional.of(user())

		expect:
		service.login(new LoginRequest("ivanov", "Secret2026")).accessToken()
	}

	def "смена пароля с неверным текущим паролем"() {
		given:
		def user = user()
		userRepository.findByIdForUpdate(7L) >> Optional.of(user)

		when:
		service.changePassword(AuthUser.from(user), new ChangePasswordRequest("Wrong2026", "Another2026"))

		then:
		def e = thrown(ApiException)
		e.status.value() == 422
		e.code == "INVALID_CURRENT_PASSWORD"
		user.tokenVersion == 2
	}

	def "вход с паролем 73 байта: #title"() {
		given:
		events.loginFailuresSince(_, _) >> []
		userRepository.findByUsernameIgnoreCase("ivanov") >> Optional.ofNullable(exists ? user() : null)

		when:
		service.login(new LoginRequest("ivanov", "a1" + "x" * 71))

		then:
		def e = thrown(ApiException)
		e.status.value() == 401
		e.code == "INVALID_CREDENTIALS"

		where:
		title               | exists
		"пользователь есть" | true
		"неизвестный логин" | false
	}

	def "смена пароля с текущим паролем 73 байта"() {
		given:
		def user = user()
		userRepository.findByIdForUpdate(7L) >> Optional.of(user)

		when:
		service.changePassword(AuthUser.from(user), new ChangePasswordRequest("a1" + "x" * 71, "Another2026"))

		then:
		def e = thrown(ApiException)
		e.status.value() == 422
		e.code == "INVALID_CURRENT_PASSWORD"
		user.tokenVersion == 2
	}

	def "успешная смена пароля"() {
		given:
		def user = user()
		userRepository.findByIdForUpdate(7L) >> Optional.of(user)

		when:
		def response = service.changePassword(AuthUser.from(user), new ChangePasswordRequest("Secret2026", "Another2026"))

		then:
		encoder.matches("Another2026", user.passwordHash)
		!user.mustChangePassword
		user.tokenVersion == 3
		user.updatedAt == NOW
		jwtService.parse(response.accessToken()).version() == 3
		1 * events.record(SecurityEventType.PASSWORD_CHANGED, "ivanov", 7L, null)
	}
}
