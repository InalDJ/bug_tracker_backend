package com.helpdesk.user.service

import spock.lang.Specification

class TemporaryPasswordGeneratorSpec extends Specification {

	def "пароли соответствуют алфавиту и содержат букву и цифру"() {
		given:
		def generator = new TemporaryPasswordGenerator()

		when:
		def samples = (1..1000).collect { generator.generate() }

		then:
		samples.every { it ==~ /[ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789]{12}/ }
		samples.every { it =~ /[A-Za-z]/ }
		samples.every { it =~ /[2-9]/ }
	}
}
