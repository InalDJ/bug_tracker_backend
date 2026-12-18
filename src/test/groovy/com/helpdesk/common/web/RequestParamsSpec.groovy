package com.helpdesk.common.web

import com.helpdesk.common.exception.ApiException
import spock.lang.Specification

class RequestParamsSpec extends Specification {

	def "строгое булево значение: #value"() {
		expect:
		RequestParams.strictBoolean("active", value) == result

		where:
		value   | result
		null    | null
		"true"  | Boolean.TRUE
		"false" | Boolean.FALSE
	}

	def "недопустимое значение: #value"() {
		when:
		RequestParams.strictBoolean("active", value)

		then:
		def e = thrown(ApiException)
		e.status.value() == 400
		e.code == "MALFORMED_REQUEST"
		e.message == "Неверное значение параметра active."

		where:
		value << ["yes", "TRUE", "1", ""]
	}
}
