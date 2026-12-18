package com.helpdesk.admin.dto;

import java.math.BigDecimal;
import java.util.Map;

public record SettingsDto(
		Integer slaWarningThresholdPercent,
		Integer slaDefaultResponseMinutes,
		Integer slaDefaultResolutionMinutes,
		Map<String, BigDecimal> priorityFactors,
		Integer autoCloseWorkingDays,
		Integer maxAssignmentsPerExecutor,
		String timezone) {
}
