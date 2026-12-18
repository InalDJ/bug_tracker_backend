package com.helpdesk.auth.service

import com.helpdesk.auth.security.InvalidTokenException
import com.helpdesk.user.entity.User
import com.helpdesk.user.entity.UserRole
import io.jsonwebtoken.Jwts
import spock.lang.Specification

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class JwtServiceSpec extends Specification {

	static final String SECRET = "test-secret-0123456789-0123456789"
	static final Instant NOW = Instant.parse("2026-01-10T10:00:00Z")

	JwtService service = serviceAt(SECRET, NOW)

	def "выпуск и разбор токена"() {
		when:
		def issued = service.issue(user())
		def claims = service.parse(issued.token())

		then:
		issued.expiresAt() == NOW.plusMillis(3_600_000)
		claims.username() == "ivanov"
		claims.userId() == 7L
		claims.role() == "OPERATOR"
		claims.version() == 3
	}

	def "просроченный токен"() {
		given:
		def token = serviceAt(SECRET, NOW.minusSeconds(7200)).issue(user()).token()

		when:
		service.parse(token)

		then:
		def e = thrown(InvalidTokenException)
		e.expired()
		e.username() == "ivanov"
	}

	def "недействительный токен: #name"() {
		when:
		service.parse(token)

		then:
		def e = thrown(InvalidTokenException)
		!e.expired()
		e.username() == null

		where:
		name              | token
		"подмена подписи" | tampered()
		"чужой ключ"      | serviceAt("other-secret-0123456789-012345678", NOW).issue(user()).token()
		"мусор"           | "garbage"
		"пустая строка"   | ""
		"alg=none"        | Jwts.builder().subject("ivanov").claim("uid", 7).claim("role", "ADMIN").claim("ver", 0).compact()
	}

	def "короткий секрет отклоняется"() {
		when:
		serviceAt("a" * 31, NOW)

		then:
		thrown(IllegalStateException)
	}

	static JwtService serviceAt(String secret, Instant now) {
		new JwtService(secret, 3_600_000, Clock.fixed(now, ZoneOffset.UTC))
	}

	static String tampered() {
		def parts = serviceAt(SECRET, NOW).issue(user()).token().split("\\.")
		def signature = parts[2]
		def first = signature.startsWith("A") ? "B" : "A"
		"${parts[0]}.${parts[1]}.${first}${signature.substring(1)}".toString()
	}

	static User user() {
		def user = new User()
		user.id = 7L
		user.username = "ivanov"
		user.role = UserRole.OPERATOR
		user.tokenVersion = 3
		user
	}
}
