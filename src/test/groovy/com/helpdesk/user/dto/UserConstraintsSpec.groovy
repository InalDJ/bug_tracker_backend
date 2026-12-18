package com.helpdesk.user.dto

import jakarta.validation.Validation
import spock.lang.Specification

class UserConstraintsSpec extends Specification {

	def "логин '#value' -> #valid"() {
		expect:
		value.matches(UserConstraints.USERNAME) == valid

		where:
		value           || valid
		"abc"           || true
		"  ivan.petrov_1-x  " || true
		"a" * 100       || true
		"a" * 101       || false
		"ab"            || false
		"иванов"        || false
		"iv an"         || false
	}

	def "e-mail '#value' -> #valid"() {
		expect:
		value.matches(UserConstraints.EMAIL) == valid

		where:
		value                          || valid
		"a@b.ru"                       || true
		"  user@helpdesk.local  "      || true
		"a@b"                          || false
		"a b@c.ru"                     || false
		"a@@b.ru"                      || false
		"a" * 250 + "@b.ru"            || true
		"a" * 251 + "@b.ru"            || false
	}

	def "ФИО с символом #code отклоняется: #type.simpleName"() {
		given:
		def factory = Validation.buildDefaultValidatorFactory()

		expect:
		!factory.validator.validateValue(type, "fullName", "Иван" + (code as char)).empty

		cleanup:
		factory?.close()

		where:
		type              | code
		UserCreateRequest | 0x85
		UserCreateRequest | 0x2028
		UserUpdateRequest | 0x85
		UserUpdateRequest | 0x2028
	}

	def "пароль '#value' -> #valid"() {
		expect:
		value.matches(UserConstraints.PASSWORD) == valid

		where:
		value              || valid
		"abcdef12"         || true
		"пароль12"         || true
		"  abc 123 "       || true
		"a1" + "x" * 70    || true
		"a1" + "x" * 71    || false
		"abc1234"          || false
		"abcdefgh"         || false
		"12345678"         || false
	}
}
