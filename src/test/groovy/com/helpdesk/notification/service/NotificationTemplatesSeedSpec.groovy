package com.helpdesk.notification.service

import com.helpdesk.notification.entity.NotificationType
import spock.lang.Shared
import spock.lang.Specification

class NotificationTemplatesSeedSpec extends Specification {

	@Shared
	List<Map<String, String>> seed = readSeed()

	private static List<Map<String, String>> readSeed() {
		def sql = NotificationTemplatesSeedSpec.getResourceAsStream('/db/migration/V10__seed_reference_data.sql')
				.getText('UTF-8')
		def pattern = ~/INSERT INTO notification_template \([^)]*\) VALUES \('([^']*)', '([^']*)', '([^']*)', E'([^']*)'\);/
		def matcher = pattern.matcher(sql)
		def rows = []
		while (matcher.find()) {
			rows << [code: matcher.group(1), name: matcher.group(2), subject: matcher.group(3),
					body: matcher.group(4).replace('\\n', '\n')]
		}
		rows
	}

	def "коды seed совпадают с NotificationType по порядку"() {
		expect:
		seed*.code == NotificationType.values()*.name()
	}

	def "в шаблонах seed нет неизвестных переменных"() {
		expect:
		seed.every { row ->
			def variables = NotificationType.valueOf(row.code).variables()
			TemplateRenderer.unknownVariables(row.subject, variables).empty &&
					TemplateRenderer.unknownVariables(row.body, variables).empty
		}
	}

	def "у сводки только получатель и список заявок"() {
		expect:
		NotificationType.SLA_DIGEST_OPERATOR.variables() == ['recipientName', 'ticketsList']
	}

	def "значения предпросмотра покрывают все переменные"() {
		expect:
		TemplateVariables.EMPTY_KEYS.size() == 17
		TemplateVariables.SAMPLE.keySet().containsAll(TemplateVariables.EMPTY_KEYS)
		NotificationType.values().every { TemplateVariables.EMPTY_KEYS.containsAll(it.variables()) }
	}
}
