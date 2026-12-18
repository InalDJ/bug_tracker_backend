package com.helpdesk.notification.service

import spock.lang.Specification

class TemplateRendererSpec extends Specification {

	def "плейсхолдеры: пробелы, пустое имя, повторы"() {
		expect:
		TemplateRenderer.placeholders(text) == names

		where:
		text                              || names
		'{{ title }}'                     || ['title']
		'{{}}'                            || ['']
		'{{b}} {{a}} {{ b }}'             || ['b', 'a']
		'без переменных {title}'          || []
	}

	def "неизвестные переменные"() {
		expect:
		TemplateRenderer.unknownVariables('{{title}} {{x}} {{}}', ['title']) == ['x', '']
	}

	def "значения вставляются буквально"() {
		expect:
		TemplateRenderer.render('A: {{ comment }}; {{comment}}', [comment: value, title: 'T']) == "A: ${value}; ${value}".toString()

		where:
		value << ['$1', 'C:\\temp\\', '{{title}}']
	}

	def "неизвестная переменная при рендеринге - ошибка"() {
		when:
		TemplateRenderer.render('{{bogus}}', [title: 'T'])

		then:
		def e = thrown(IllegalStateException)
		e.message == 'Неизвестная переменная шаблона: bogus'
	}

	def "усечение по кодовым точкам: #text до #max"() {
		expect:
		TemplateRenderer.truncate(text, max) == result

		where:
		text       | max || result
		'abc'      | 3   || 'abc'
		'abcd'     | 3   || 'abc'
		'😀😀😀'    | 3   || '😀😀😀'
		'a😀😀b'    | 2   || 'a😀'
	}
}
