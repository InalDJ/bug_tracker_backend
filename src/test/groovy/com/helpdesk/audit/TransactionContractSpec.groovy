package com.helpdesk.audit

import com.helpdesk.audit.entity.SecurityEventType
import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.auth.dto.LoginRequest
import com.helpdesk.auth.service.AuthService
import com.helpdesk.auth.service.LoginAttemptService
import com.helpdesk.common.exception.ApiException
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import spock.lang.Specification

class TransactionContractSpec extends Specification {

	def "событие безопасности пишется в транзакции вызывающего"() {
		given:
		def method = SecurityEventService.getMethod("record", SecurityEventType, String, Long, String)

		expect:
		method.getAnnotation(Transactional).propagation() == Propagation.REQUIRED
	}

	def "неудачный вход не откатывает транзакцию"() {
		given:
		def method = AuthService.getMethod("login", LoginRequest)

		expect:
		method.getAnnotation(Transactional).noRollbackFor().toList().contains(ApiException)
	}

	def "проверка лимита попыток не имеет своей транзакционной границы"() {
		expect:
		LoginAttemptService.getAnnotation(Transactional) == null
		LoginAttemptService.declaredMethods.every { it.getAnnotation(Transactional) == null }
	}
}
