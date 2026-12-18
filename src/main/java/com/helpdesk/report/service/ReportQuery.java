package com.helpdesk.report.service;

import com.helpdesk.report.dto.ReportGranularity;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Проверенные параметры отчета; обе даты периода включительно. */
public record ReportQuery(LocalDate start, LocalDate end, ReportGranularity granularity) {

	public long days() {
		return ChronoUnit.DAYS.between(start, end) + 1;
	}

	public Instant from(ZoneId zone) {
		return start.atStartOfDay(zone).toInstant();
	}

	/** Верхняя граница, не включается. */
	public Instant to(ZoneId zone) {
		return end.plusDays(1).atStartOfDay(zone).toInstant();
	}
}
