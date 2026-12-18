package com.helpdesk.common.util

import spock.lang.Specification

class TextRulesSpec extends Specification {

	private static String around(int code) {
		"a" + String.valueOf((char) code) + "b"
	}

	def "символ #code: одна строка #single, несколько строк #multi"() {
		expect:
		TextRules.isSingleLine(around(code)) == single
		TextRules.isMultiLine(around(code)) == multi

		where:
		code   || single | multi
		0x20   || true   | true
		0x00   || false  | false
		0x09   || false  | true
		0x0A   || false  | true
		0x0D   || false  | true
		0x1F   || false  | false
		0x7F   || false  | false
		0x85   || false  | false
		0x9F   || false  | false
		0xA0   || true   | true
		0x2028 || false  | true
		0x2029 || false  | true
	}

	def "null допустим"() {
		expect:
		TextRules.isSingleLine(null)
		TextRules.isMultiLine(null)
		TextRules.toSingleLine(null) == null
	}

	def "приведение к одной строке"() {
		expect:
		TextRules.toSingleLine("a\r\nb\tc" + around(0x2028) + "😀") == "a  b ca b😀"
	}
}
