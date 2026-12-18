package com.helpdesk.admin.service

import com.helpdesk.admin.dto.SettingsDto
import com.helpdesk.admin.entity.AppSetting
import com.helpdesk.admin.repository.AppSettingRepository
import com.helpdesk.audit.entity.SecurityEventType
import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.auth.security.AuthUser
import com.helpdesk.common.exception.ApiException
import com.helpdesk.user.entity.UserRole
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import spock.lang.Specification

class SettingsServiceSpec extends Specification {

	AppSettingRepository repository = Mock()
	SecurityEventService securityEventService = Mock()
	Clock clock = Clock.fixed(Instant.parse('2026-06-08T09:00:00Z'), ZoneOffset.UTC)
	SettingsService service = new SettingsService(repository, securityEventService, clock, 10, 'Europe/Moscow')
	AuthUser actor = new AuthUser(7L, 'admin', UserRole.ADMIN, false)

	def "get возвращает значения сидов"() {
		given:
		repository.findAll() >> seeded()

		when:
		def dto = service.get()

		then:
		dto.slaWarningThresholdPercent() == 80
		dto.slaDefaultResponseMinutes() == 1440
		dto.slaDefaultResolutionMinutes() == 2400
		dto.priorityFactors().keySet() as List == ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL']
		dto.priorityFactors().values().every { it == 1.0G }
		dto.autoCloseWorkingDays() == 3
		dto.maxAssignmentsPerExecutor() == 10
		dto.timezone() == 'Europe/Moscow'
	}

	def "лимит назначений берется из таблицы, если ключ есть"() {
		given:
		repository.findAll() >> seeded() + [setting('routing.max_assignments_per_executor', '25')]

		expect:
		service.maxAssignmentsPerExecutor() == 25
	}

	def "неверный фактор и неизвестный приоритет отклоняются"() {
		when:
		service.update(actor, dto(1440, 2400, [LOW: 1.0G, MEDIUM: 1.0G, HIGH: 0.15G, CRITICAL: 1.0G, URGENT: 1.0G]))

		then:
		def e = thrown(ApiException)
		e.errors*.field() == ['priorityFactors.HIGH', 'priorityFactors']
		0 * repository.saveAll(_)
	}

	def "норматив решения меньше норматива реакции отклоняется"() {
		when:
		service.update(actor, dto(600, 500, factors(1.0G)))

		then:
		def e = thrown(ApiException)
		e.errors*.field() == ['slaDefaultResolutionMinutes']
	}

	def "изменение сохраняется и записывается в журнал"() {
		given:
		repository.findAll() >> seeded()
		def saved = []

		when:
		service.update(actor, dto(1440, 2400, factors(1.50G)))

		then:
		1 * repository.saveAll(_) >> { args -> saved.addAll(args[0]); args[0] }
		def high = saved.find { it.settingKey == 'sla.priority_factor.HIGH' }
		high.value == '1.5'
		high.updatedBy == 7L
		1 * securityEventService.record(SecurityEventType.SETTINGS_CHANGED, 'admin', 7L, 'Изменены параметры SLA')
	}

	private static SettingsDto dto(int response, int resolution, Map<String, BigDecimal> priorityFactors) {
		new SettingsDto(80, response, resolution, priorityFactors, 3, 10, null)
	}

	private static Map<String, BigDecimal> factors(BigDecimal high) {
		[LOW: 1.0G, MEDIUM: 1.0G, HIGH: high, CRITICAL: 1.0G]
	}

	private static List<AppSetting> seeded() {
		[
				setting('sla.warning_threshold_percent', '80'),
				setting('sla.default_response_minutes', '1440'),
				setting('sla.default_resolution_minutes', '2400'),
				setting('sla.priority_factor.LOW', '1.0'),
				setting('sla.priority_factor.MEDIUM', '1.0'),
				setting('sla.priority_factor.HIGH', '1.0'),
				setting('sla.priority_factor.CRITICAL', '1.0'),
				setting('ticket.auto_close_working_days', '3')
		]
	}

	private static AppSetting setting(String key, String value) {
		new AppSetting(settingKey: key, value: value)
	}
}
