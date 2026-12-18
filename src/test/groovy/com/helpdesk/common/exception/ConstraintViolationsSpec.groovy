package com.helpdesk.common.exception

import java.sql.SQLException
import org.hibernate.exception.ConstraintViolationException
import org.springframework.dao.DataIntegrityViolationException
import spock.lang.Specification

class ConstraintViolationsSpec extends Specification {

	private static DataIntegrityViolationException violation(String constraint) {
		new DataIntegrityViolationException("x",
				new ConstraintViolationException("dup", new SQLException("dup"), constraint))
	}

	private static DataIntegrityViolationException violation(String constraint, String sql) {
		new DataIntegrityViolationException("x",
				new ConstraintViolationException("fk", new SQLException("fk"), sql, constraint))
	}

	def "занятый e-mail дает 409 EMAIL_TAKEN с полем email"() {
		when:
		def api = ConstraintViolations.toApiException(violation("ux_users_email_lower")).orElseThrow()

		then:
		api.status.value() == 409
		api.code == "EMAIL_TAKEN"
		api.message == "E-mail уже используется."
		api.errors*.field() == ["email"]
	}

	def "ограничение #constraint -> #code"() {
		when:
		def api = ConstraintViolations.toApiException(violation(constraint)).orElseThrow()

		then:
		api.status.value() == 409
		api.code == code
		api.errors*.field() == fields

		where:
		constraint                       || code                  | fields
		"ux_users_username_lower"        || "USERNAME_TAKEN"      | ["username"]
		"public.UX_USERS_EMAIL_LOWER"    || "EMAIL_TAKEN"         | ["email"]
		"ux_category_parent_name"        || "CATEGORY_NAME_TAKEN" | ["name"]
		"ux_executor_group_name"         || "GROUP_NAME_TAKEN"    | ["name"]
	}

	def "внешний ключ #constraint при удалении -> 409 CATEGORY_IN_USE"() {
		when:
		def api = ConstraintViolations.toApiException(
				violation(constraint, "delete from category where id=?")).orElseThrow()

		then:
		api.status.value() == 409
		api.code == "CATEGORY_IN_USE"
		api.errors*.field() == []

		where:
		constraint << ["ticket_category_id_fkey", "category_parent_id_fkey"]
	}

	def "внешний ключ категории не при удалении не сопоставляется"() {
		expect:
		ConstraintViolations.toApiException(
				violation("ticket_category_id_fkey", "insert into ticket (category_id) values (?)")).empty
	}

	def "неизвестное ограничение не сопоставляется"() {
		expect:
		ConstraintViolations.toApiException(violation("other_check")).empty
	}
}
