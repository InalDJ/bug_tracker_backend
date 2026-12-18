package com.helpdesk.common.web

import com.helpdesk.common.exception.RequestBodyTooLargeException
import jakarta.servlet.FilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import spock.lang.Specification
import tools.jackson.databind.json.JsonMapper

import java.nio.charset.StandardCharsets

class JsonBodySizeFilterSpec extends Specification {

	FilterChain chain = Mock()
	JsonBodySizeFilter filter = new JsonBodySizeFilter(new ProblemResponseWriter(JsonMapper.builder().build()))
	MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/x")
	MockHttpServletResponse response = new MockHttpServletResponse()

	def "слишком большое JSON-тело дает 413"() {
		given:
		request.contentType = "application/json;charset=UTF-8"
		request.content = new byte[1_048_577]

		when:
		filter.doFilter(request, response, chain)

		then:
		0 * chain._
		response.status == 413
		response.getContentAsString(StandardCharsets.UTF_8).contains('"code":"MALFORMED_REQUEST"')
	}

	def "слишком большое тело application/merge-patch+json дает 413"() {
		given:
		request.contentType = "application/merge-patch+json"
		request.content = new byte[1_048_577]

		when:
		filter.doFilter(request, response, chain)

		then:
		0 * chain._
		response.status == 413
	}

	def "тело без Content-Length больше лимита обрывается при чтении"() {
		given:
		def chunked = chunkedRequest(1_048_577)

		when:
		filter.doFilter(chunked, response, chain)

		then:
		1 * chain.doFilter(_, response) >> { req, res -> req.inputStream.readAllBytes() }
		thrown(RequestBodyTooLargeException)
	}

	def "тело без Content-Length в пределах лимита читается"() {
		given:
		def chunked = chunkedRequest(1_048_576)

		when:
		filter.doFilter(chunked, response, chain)

		then:
		1 * chain.doFilter(_, response) >> { req, res -> req.inputStream.readAllBytes() }
		noExceptionThrown()
	}

	private static MockHttpServletRequest chunkedRequest(int size) {
		def chunked = new MockHttpServletRequest("POST", "/api/x") {
			@Override
			long getContentLengthLong() {
				-1L
			}
		}
		chunked.contentType = "application/json"
		chunked.content = new byte[size]
		chunked
	}

	def "запрос проходит: #type, #size байт"() {
		given:
		request.contentType = type
		request.content = new byte[size]

		when:
		filter.doFilter(request, response, chain)

		then:
		1 * chain.doFilter(request, response)

		where:
		type                       | size
		"application/json"         | 1_048_576
		"multipart/form-data"      | 2_000_000
		"application/octet-stream" | 2_000_000
		null                       | 2_000_000
	}
}
