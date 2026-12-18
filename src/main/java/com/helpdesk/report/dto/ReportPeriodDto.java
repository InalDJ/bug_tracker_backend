package com.helpdesk.report.dto;

import java.time.LocalDate;

public record ReportPeriodDto(LocalDate start, LocalDate end, ReportGranularity granularity) {
}
