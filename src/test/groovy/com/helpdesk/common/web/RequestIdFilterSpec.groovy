package com.helpdesk.common.web

import jakarta.servlet.Filter
import jakarta.servlet.Servlet
import org.slf4j.MDC
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import spock.lang.Specification

class RequestIdFilterSpec extends Specification {

	RequestIdFilter filter = new RequestIdFilter()
	MockHttpServletRequest request = new MockHttpServletRequest()
	MockHttpServletResponse response = new MockHttpServletResponse()
	String idInChain = null
	MockFilterChain chain = new MockFilterChain(Mock(Servlet), { req, res, next ->
		idInChain = MDC.get(RequestIdFilter.MDC_KEY)
	} as Filter)

	def "корректный заголовок возвращается без изменений"() {
		given:
		request.addHeader(RequestIdFilter.HEADER, header)

		when:
		filter.doFilter(request, response, chain)

		then:
		response.getHeader(RequestIdFilter.HEADER) == header
		idInChain == header
		MDC.get(RequestIdFilter.MDC_KEY) == null

		where:
		header << ["it-123", "A.b_c-9", "a" * 64]
	}

	def "при отсутствующем или некорректном заголовке генерируется UUID"() {
		given:
		if (header != null) {
			request.addHeader(RequestIdFilter.HEADER, header)
		}

		when:
		filter.doFilter(request, response, chain)

		then:
		def id = response.getHeader(RequestIdFilter.HEADER)
		id != header
		UUID.fromString(id).toString() == id
		idInChain == id
		MDC.get(RequestIdFilter.MDC_KEY) == null

		where:
		header << [null, "", "bad id\r\n", "a" * 65]
	}
}
