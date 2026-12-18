package com.helpdesk.user.service

import com.helpdesk.user.entity.User
import com.helpdesk.user.entity.UserRole
import com.helpdesk.user.repository.UserRepository
import org.springframework.security.crypto.password.PasswordEncoder
import spock.lang.Specification

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class AdminBootstrapRunnerSpec extends Specification {

	static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z")

	UserRepository repository = Mock()
	PasswordEncoder encoder = Mock()
	Clock clock = Clock.fixed(NOW, ZoneOffset.UTC)

	private AdminBootstrapRunner runner(String username = "admin", String password = "Admin2026",
			String email = "admin@helpdesk.local") {
		new AdminBootstrapRunner(repository, encoder, clock, username, password, email)
	}

	def "если активный администратор есть, ничего не сохраняется"() {
		given:
		repository.existsByRoleAndActiveTrue(UserRole.ADMIN) >> true

		when:
		runner().run(null)

		then:
		0 * repository.save(_)
	}

	def "пустая переменная администратора приводит к ошибке"() {
		when:
		runner(username, password, email).run(null)

		then:
		def e = thrown(IllegalStateException)
		e.message == "Нет активного администратора: задайте ADMIN_USERNAME, ADMIN_PASSWORD и ADMIN_EMAIL"
		0 * repository.save(_)

		where:
		username | password    | email
		""       | "Admin2026" | "admin@helpdesk.local"
		"admin"  | " "         | "admin@helpdesk.local"
		"admin"  | "Admin2026" | ""
	}

	def "занятое имя пользователя приводит к ошибке"() {
		given:
		repository.existsByUsernameIgnoreCase("admin") >> true

		when:
		runner().run(null)

		then:
		def e = thrown(IllegalStateException)
		e.message == "Пользователь admin существует, но не является активным администратором"
		0 * repository.save(_)
	}

	def "занятый адрес почты приводит к ошибке"() {
		given:
		repository.existsByEmailIgnoreCase("admin@helpdesk.local") >> true

		when:
		runner().run(null)

		then:
		def e = thrown(IllegalStateException)
		e.message == "Адрес admin@helpdesk.local уже занят другим пользователем"
		0 * repository.save(_)
	}

	def "создается начальный администратор"() {
		given:
		repository.existsByEmailIgnoreCase("admin@helpdesk.local") >> false
		User saved = null

		when:
		runner(" admin ", "Admin2026", " admin@helpdesk.local ").run(null)

		then:
		1 * encoder.encode("Admin2026") >> "hash"
		1 * repository.save(_ as User) >> { User user ->
			saved = user
			user
		}
		saved.username == "admin"
		saved.passwordHash == "hash"
		saved.fullName == "Администратор"
		saved.email == "admin@helpdesk.local"
		saved.role == UserRole.ADMIN
		saved.active
		saved.mustChangePassword
		saved.tokenVersion == 0
		saved.createdAt == NOW
		saved.updatedAt == NOW
	}
}
