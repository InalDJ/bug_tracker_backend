package com.helpdesk.report.dto;

public record ReportSlaDto(long evaluated, long met, long breached, Double compliancePercent, long responseBreached) {
}
