package com.helpdesk.report.dto;

public record AssigneeReportRowDto(long userId, String fullName, long assigned, long closed,
		Double avgResolutionMinutes, long slaBreaches) {
}
