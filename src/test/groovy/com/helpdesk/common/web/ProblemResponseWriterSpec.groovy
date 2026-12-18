package com.helpdesk.common.web

import org.slf4j.MDC
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

import java.nio.charset.StandardCharsets

class ProblemResponseWriterSpec extends Specification {

	JsonMapper jsonMapper = JsonMapper.builder().build()
	ProblemResponseWriter writer = new ProblemResponseWriter(jsonMapper)
	MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/x")
	MockHttpServletResponse response = new MockHttpServletResponse()

	def cleanup() {
		MDC.remove(RequestIdFilter.MDC_KEY)
	}

	def "пишет problem+json"() {
		given:
		MDC.put(RequestIdFilter.MDC_KEY, "trace-1")

		when:
		writer.write(request, response, HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав.")
		def body = jsonMapper.readValue(response.getContentAsString(StandardCharsets.UTF_8), Map)

		then:
		response.status == 403
		response.contentType.startsWith("application/problem+json")
		response.characterEncoding == "UTF-8"
		body.type == "about:blank"
		body.title == "Forbidden"
		body.status == 403
		body.detail == "Недостаточно прав."
		body.instance == "/api/x"
		body.code == "FORBIDDEN"
		body.traceId == "trace-1"
		!body.containsKey("errors")
		response.getHeader("WWW-Authenticate") == null
	}

	def "ответ 401 содержит WWW-Authenticate"() {
		when:
		writer.write(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Требуется вход в систему.")

		then:
		response.status == 401
		response.getHeader("WWW-Authenticate") == 'Bearer realm="helpdesk"'
	}

	def "отправленный ответ не изменяется"() {
		given:
		response.committed = true

		when:
		writer.write(request, response, HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав.")

		then:
		response.status == 200
		response.contentAsString == ""
	}
}
