package com.helpdesk.user.dto

import jakarta.validation.ConstraintValidatorContext
import spock.lang.Specification

class ValidPasswordValidatorSpec extends Specification {

	def validator = new ValidPasswordValidator()
	def context = Mock(ConstraintValidatorContext)

	def "пароль подходит: #title"() {
		when:
		def valid = validator.isValid(value, context)

		then:
		valid
		0 * context._

		where:
		title                         | value
		"null"                        | null
		"72 символа ASCII"            | "a1" + "x" * 70
		"35 кириллических и цифра"    | "я" * 35 + "1"
	}

	def "пароль не по шаблону получает сообщение по умолчанию: #title"() {
		when:
		def valid = validator.isValid(value, context)

		then:
		!valid
		0 * context._
		ValidPassword.getMethod("message").defaultValue == UserConstraints.PASSWORD_MSG

		where:
		title               | value
		"73 символа ASCII"  | "a1" + "x" * 71
		"без цифры"         | "abcdefgh"
	}

	def "36 кириллических букв и цифра не помещаются в 72 байта"() {
		given:
		def builder = Mock(ConstraintValidatorContext.ConstraintViolationBuilder)

		when:
		def valid = validator.isValid("я" * 36 + "1", context)

		then:
		!valid
		1 * context.disableDefaultConstraintViolation()
		1 * context.buildConstraintViolationWithTemplate(UserConstraints.PASSWORD_BYTES_MSG) >> builder
		1 * builder.addConstraintViolation() >> context
	}
}
