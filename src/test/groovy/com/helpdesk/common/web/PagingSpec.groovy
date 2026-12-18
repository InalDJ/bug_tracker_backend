package com.helpdesk.common.web

import com.helpdesk.common.exception.ApiException
import org.springframework.data.domain.Sort
import spock.lang.Specification

class PagingSpec extends Specification {

	def "значения по умолчанию и заданные: page=#page size=#size"() {
		when:
		def result = Paging.of(page, size, Sort.by("id"))

		then:
		result.pageNumber == number
		result.pageSize == pageSize
		result.sort == Sort.by("id")

		where:
		page | size  | number | pageSize
		null | null  | 0      | 20
		"3"  | "1"   | 3      | 1
		"0"  | "100" | 0      | 100
	}

	def "неверный page: #page"() {
		when:
		Paging.of(page, null, Sort.unsorted())

		then:
		def e = thrown(ApiException)
		e.status.value() == 400
		e.code == "MALFORMED_REQUEST"
		e.message == "Неверное значение параметра page."

		where:
		page << ["-1", "abc", "", "1234567890"]
	}

	def "смещение больше int отклоняется"() {
		when:
		Paging.of("21474837", "100", Sort.unsorted())

		then:
		def e = thrown(ApiException)
		e.status.value() == 400
		e.code == "MALFORMED_REQUEST"
		e.message == "Неверное значение параметра page."
	}

	def "наибольшая допустимая страница"() {
		expect:
		Paging.of("21474836", "100", Sort.unsorted()).pageNumber == 21474836
	}

	def "неверный size: #size"() {
		when:
		Paging.of(null, size, Sort.unsorted())

		then:
		def e = thrown(ApiException)
		e.status.value() == 400
		e.code == "VALIDATION_FAILED"
		e.errors*.field() == ["size"]

		where:
		size << ["0", "101", "-5", "x"]
	}
}
