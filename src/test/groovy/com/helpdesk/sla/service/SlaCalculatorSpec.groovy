package com.helpdesk.sla.service

import com.helpdesk.admin.service.SettingsService
import com.helpdesk.catalog.entity.Category
import com.helpdesk.catalog.repository.CategoryRepository
import com.helpdesk.ticket.entity.TicketPriority
import java.time.Instant
import spock.lang.Specification

class SlaCalculatorSpec extends Specification {

	static final Instant CREATED = Instant.parse('2026-06-09T09:00:00Z')

	CategoryRepository categories = Stub()
	SettingsService settings = Stub()
	WorkingTimeCalculator workingTime = Stub()
	SlaCalculator calculator = new SlaCalculator(categories, settings, workingTime)

	def setup() {
		settings.priorityFactor(_) >> 1.0
		settings.defaultResponseMinutes() >> 100
		settings.defaultResolutionMinutes() >> 1000
		settings.warningThresholdPercent() >> 80
		workingTime.addWorkingMinutes(_, _) >> { Instant start, long minutes -> start.plusSeconds(minutes * 60) }
	}

	private static Instant after(long minutes) {
		CREATED.plusSeconds(minutes * 60)
	}

	def "нормативы берутся из категории, затем из родителя"() {
		given:
		categories.findById(2L) >> Optional.of(new Category(parentId: 1L, slaResponseMinutes: 10))
		categories.findById(1L) >> Optional.of(new Category(slaResponseMinutes: 50, slaResolutionMinutes: 500))

		expect:
		calculator.calculate(CREATED, 2L, TicketPriority.MEDIUM) ==
				new SlaDeadlines(after(10), after(8), after(500), after(400))
	}

	def "без категории действуют нормативы по умолчанию"() {
		expect:
		calculator.calculate(CREATED, null, TicketPriority.MEDIUM) ==
				new SlaDeadlines(after(100), after(80), after(1000), after(800))
	}

	def "автозакрытие считается через число рабочих дней из настроек"() {
		given:
		settings.autoCloseWorkingDays() >> 3
		workingTime.addWorkingDays(CREATED, 3) >> after(1)

		expect:
		calculator.autoCloseAt(CREATED) == after(1)
	}

	def "эффективный норматив: #base * #factor = #result"() {
		expect:
		SlaCalculator.effective(base, factor) == result

		where:
		base | factor || result
		5    | 0.5    || 3
		1    | 0.1    || 1
	}

	def "порог предупреждения: #eff при #threshold% = #result"() {
		expect:
		SlaCalculator.warning(eff, threshold) == result

		where:
		eff | threshold || result
		1   | 80        || 1
		100 | 80        || 80
	}
}
