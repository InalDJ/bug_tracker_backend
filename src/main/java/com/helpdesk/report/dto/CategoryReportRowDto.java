package com.helpdesk.report.dto;

public record CategoryReportRowDto(Long categoryId, String categoryName, long total, long closed,
		Double avgResolutionMinutes, long slaBreaches, Double avgFirstResponseMinutes) {
}
