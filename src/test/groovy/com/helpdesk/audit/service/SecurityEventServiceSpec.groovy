package com.helpdesk.audit.service

import com.helpdesk.audit.entity.SecurityEvent
import com.helpdesk.audit.entity.SecurityEventType
import com.helpdesk.audit.repository.SecurityEventRepository
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import spock.lang.Specification

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class SecurityEventServiceSpec extends Specification {

	static final Instant NOW = Instant.parse("2026-01-10T10:00:00Z")

	SecurityEventRepository repository = Mock()
	SecurityEventService service = new SecurityEventService(repository, Clock.fixed(NOW, ZoneOffset.UTC),
			ZoneId.of("Europe/Moscow"))

	def cleanup() {
		RequestContextHolder.resetRequestAttributes()
	}

	def "берет данные запроса и обрезает длинные поля"() {
		given:
		def request = new MockHttpServletRequest("PROPPATCHXYZ", "/" + "p" * 300)
		request.remoteAddr = "1" * 60
		RequestContextHolder.requestAttributes = new ServletRequestAttributes(request)
		SecurityEvent saved = null

		when:
		service.record(SecurityEventType.LOGIN_FAILURE, "u" * 150, 5L, "d" * 1100)

		then:
		1 * repository.save(_) >> { args -> saved = args[0]; saved }
		saved.type == SecurityEventType.LOGIN_FAILURE
		saved.username.length() == 100
		saved.userId == 5L
		saved.ip.length() == 45
		saved.method == "PROPPATCHX"
		saved.path.length() == 255
		saved.details.length() == 1000
		saved.createdAt == NOW
	}

	def "поля журнала приводятся к одной строке"() {
		given:
		SecurityEvent saved = null

		when:
		service.record(SecurityEventType.LOGIN_FAILURE, "a\r\nb", null, "c\r\nd")

		then:
		1 * repository.save(_) >> { args -> saved = args[0]; saved }
		saved.username == "a  b"
		saved.details == "c  d"
	}

	def "без запроса ip, method и path пустые"() {
		given:
		SecurityEvent saved = null

		when:
		service.record(SecurityEventType.USER_CREATED, null, null, null)

		then:
		1 * repository.save(_) >> { args -> saved = args[0]; saved }
		saved.ip == null
		saved.method == null
		saved.path == null
		saved.username == null
		saved.details == null
	}

	def "неудачные входы запрашиваются по типу LOGIN_FAILURE"() {
		when:
		def result = service.loginFailuresSince("ivanov", NOW)

		then:
		1 * repository.findCreatedAtSince(SecurityEventType.LOGIN_FAILURE, "ivanov", NOW) >> [NOW]
		result == [NOW]
	}
}
