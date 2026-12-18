package com.helpdesk.auth.security

import com.helpdesk.common.web.ProblemResponseWriter
import com.helpdesk.user.entity.UserRole
import jakarta.servlet.FilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

import java.nio.charset.StandardCharsets

class PasswordChangeRequiredFilterSpec extends Specification {

	FilterChain chain = Mock()
	PasswordChangeRequiredFilter filter =
			new PasswordChangeRequiredFilter(new ProblemResponseWriter(JsonMapper.builder().build()))
	MockHttpServletResponse response = new MockHttpServletResponse()

	def cleanup() {
		SecurityContextHolder.clearContext()
	}

	def "при обязательной смене пароля запрещено: #method #uri"() {
		given:
		authenticate(true)

		when:
		filter.doFilter(new MockHttpServletRequest(method, uri), response, chain)

		then:
		0 * chain._
		response.status == 403
		response.getContentAsString(StandardCharsets.UTF_8).contains('"code":"PASSWORD_CHANGE_REQUIRED"')

		where:
		method | uri
		"GET"  | "/api/tickets"
		"POST" | "/api/auth/me"
		"GET"  | "/api/auth/change-password"
	}

	def "разрешенные запросы проходят: #method #uri, mustChange=#mustChange"() {
		given:
		authenticate(mustChange)

		when:
		filter.doFilter(new MockHttpServletRequest(method, uri), response, chain)

		then:
		1 * chain.doFilter(_, _)

		where:
		method | uri                         | mustChange
		"GET"  | "/api/auth/me"              | true
		"POST" | "/api/auth/change-password" | true
		"GET"  | "/api/tickets"              | false
	}

	def "анонимный запрос проходит"() {
		when:
		filter.doFilter(new MockHttpServletRequest("GET", "/api/tickets"), response, chain)

		then:
		1 * chain.doFilter(_, _)
	}

	private static void authenticate(boolean mustChange) {
		def principal = new AuthUser(1L, "ivanov", UserRole.ADMIN, mustChange)
		SecurityContextHolder.context.authentication =
				UsernamePasswordAuthenticationToken.authenticated(principal, null, [])
	}
}
