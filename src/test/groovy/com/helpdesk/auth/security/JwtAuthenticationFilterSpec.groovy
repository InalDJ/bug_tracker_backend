package com.helpdesk.auth.security

import com.helpdesk.audit.entity.SecurityEventType
import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.auth.service.JwtService
import com.helpdesk.common.web.ProblemResponseWriter
import com.helpdesk.user.entity.User
import com.helpdesk.user.entity.UserRole
import com.helpdesk.user.repository.UserRepository
import jakarta.servlet.FilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

import java.time.Clock
import java.time.Instant

class JwtAuthenticationFilterSpec extends Specification {

	static final String SECRET = "test-secret-0123456789-0123456789"

	JwtService jwtService = new JwtService(SECRET, 3_600_000, Clock.systemUTC())
	UserRepository userRepository = Mock()
	SecurityEventService securityEventService = Mock()
	FilterChain chain = Mock()
	JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userRepository, securityEventService,
			new ProblemResponseWriter(JsonMapper.builder().build()))

	MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tickets")
	MockHttpServletResponse response = new MockHttpServletResponse()

	def cleanup() {
		SecurityContextHolder.clearContext()
	}

	def "без Bearer-токена запрос проходит анонимно: #header"() {
		given:
		if (header != null) {
			request.addHeader("Authorization", header)
		}

		when:
		filter.doFilter(request, response, chain)

		then:
		1 * chain.doFilter(request, response)
		0 * securityEventService._
		SecurityContextHolder.context.authentication == null

		where:
		header << [null, "Basic dXNlcjpwYXNz"]
	}

	def "действительный токен устанавливает аутентификацию"() {
		given:
		def user = user()
		bearer(jwtService.issue(user).token())

		when:
		filter.doFilter(request, response, chain)

		then:
		1 * userRepository.findById(7L) >> Optional.of(user)
		1 * chain.doFilter(request, response)
		def authentication = SecurityContextHolder.context.authentication
		authentication.principal == AuthUser.from(user)
		authentication.authorities*.authority == ["ROLE_OPERATOR"]
	}

	def "просроченный токен"() {
		given:
		def past = new JwtService(SECRET, 1000, Clock.offset(Clock.systemUTC(), java.time.Duration.ofDays(-1)))
		bearer(past.issue(user()).token())

		when:
		filter.doFilter(request, response, chain)

		then:
		1 * securityEventService.record(SecurityEventType.TOKEN_REJECTED, "ivanov", null, _)
		0 * chain._
		response.status == 401
		response.getHeader("WWW-Authenticate") == 'Bearer realm="helpdesk"'
		response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8).contains('"code":"TOKEN_EXPIRED"')
	}

	def "токен отклоняется: #name"() {
		given:
		def token = jwtService.issue(user()).token()
		bearer(token)
		def stored = user()
		change(stored)

		when:
		filter.doFilter(request, response, chain)

		then:
		1 * userRepository.findById(7L) >> (missing ? Optional.empty() : Optional.of(stored))
		1 * securityEventService.record(SecurityEventType.TOKEN_REJECTED, "ivanov", null, _)
		0 * chain._
		response.status == 401
		response.getHeader("WWW-Authenticate") == 'Bearer realm="helpdesk"'
		response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8).contains('"code":"UNAUTHORIZED"')
		SecurityContextHolder.context.authentication == null

		where:
		name               | missing | change
		"нет пользователя" | true    | { User u -> }
		"неактивен"        | false   | { User u -> u.active = false }
		"другая версия"    | false   | { User u -> u.tokenVersion = 4 }
		"другая роль"      | false   | { User u -> u.role = UserRole.ADMIN }
	}

	private void bearer(String token) {
		request.addHeader("Authorization", "Bearer " + token)
	}

	private static User user() {
		def user = new User()
		user.id = 7L
		user.username = "ivanov"
		user.role = UserRole.OPERATOR
		user.active = true
		user.tokenVersion = 3
		user
	}
}
