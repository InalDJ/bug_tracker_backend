package com.helpdesk.sla.service;

import com.helpdesk.admin.service.SettingsService;
import com.helpdesk.catalog.entity.Category;
import com.helpdesk.catalog.repository.CategoryRepository;
import com.helpdesk.ticket.entity.TicketPriority;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
public class SlaCalculator {

	private final CategoryRepository categoryRepository;
	private final SettingsService settings;
	private final WorkingTimeCalculator workingTime;

	public SlaCalculator(CategoryRepository categoryRepository, SettingsService settings,
			WorkingTimeCalculator workingTime) {
		this.categoryRepository = categoryRepository;
		this.settings = settings;
		this.workingTime = workingTime;
	}

	public SlaDeadlines calculate(Instant createdAt, Long categoryId, TicketPriority priority) {
		Category category = find(categoryId);
		Category parent = category == null ? null : find(category.getParentId());
		BigDecimal factor = settings.priorityFactor(priority);
		long response = effective(
				base(category, parent, Category::getSlaResponseMinutes, settings.defaultResponseMinutes()), factor);
		long resolution = effective(
				base(category, parent, Category::getSlaResolutionMinutes, settings.defaultResolutionMinutes()), factor);
		int threshold = settings.warningThresholdPercent();
		return new SlaDeadlines(
				workingTime.addWorkingMinutes(createdAt, response),
				workingTime.addWorkingMinutes(createdAt, warning(response, threshold)),
				workingTime.addWorkingMinutes(createdAt, resolution),
				workingTime.addWorkingMinutes(createdAt, warning(resolution, threshold)));
	}

	public Instant autoCloseAt(Instant resolvedAt) {
		return workingTime.addWorkingDays(resolvedAt, settings.autoCloseWorkingDays());
	}

	static long effective(int base, BigDecimal factor) {
		return Math.max(1, BigDecimal.valueOf(base).multiply(factor).setScale(0, RoundingMode.HALF_UP).longValueExact());
	}

	static long warning(long eff, int threshold) {
		return (eff * threshold + 99) / 100;
	}

	private Category find(Long id) {
		return id == null ? null : categoryRepository.findById(id).orElse(null);
	}

	private static int base(Category category, Category parent, Function<Category, Integer> minutes, int fallback) {
		if (category != null && minutes.apply(category) != null) {
			return minutes.apply(category);
		}
		if (parent != null && minutes.apply(parent) != null) {
			return minutes.apply(parent);
		}
		return fallback;
	}
}
