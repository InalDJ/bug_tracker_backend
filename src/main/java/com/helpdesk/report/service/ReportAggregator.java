package com.helpdesk.report.service;

import com.helpdesk.notification.service.TemplateVariables;
import com.helpdesk.report.dto.AssigneeReportRowDto;
import com.helpdesk.report.dto.CategoryReportRowDto;
import com.helpdesk.report.dto.PriorityReportRowDto;
import com.helpdesk.report.dto.ReportGranularity;
import com.helpdesk.report.dto.ReportPeriodDto;
import com.helpdesk.report.dto.ReportRatingDto;
import com.helpdesk.report.dto.ReportSlaDto;
import com.helpdesk.report.dto.ReportSummaryDto;
import com.helpdesk.report.dto.TimelinePointDto;
import com.helpdesk.report.repository.ReportTicketRow;
import com.helpdesk.ticket.entity.TicketStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Collator;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/** Расчет сводки по строкам когорты (раздел 13 плана, contract-appendix.md, раздел Д). */
public final class ReportAggregator {

	private static final String NO_CATEGORY = "Без категории";

	private ReportAggregator() {
	}

	public static ReportSummaryDto summarize(ReportQuery q, List<ReportTicketRow> cohort,
			List<Instant> closedAtInPeriod, ZoneId zone) {
		List<ReportTicketRow> closed = closedRows(cohort);
		Map<TicketStatus, Long> byStatus = new EnumMap<>(TicketStatus.class);
		cohort.forEach(row -> byStatus.merge(row.status(), 1L, Long::sum));

		long breached = resolutionBreaches(closed);
		long met = closed.size() - breached;
		ReportSlaDto sla = new ReportSlaDto(closed.size(), met, breached,
				closed.isEmpty() ? null : ratio(met * 100, closed.size(), 1),
				cohort.stream().filter(ReportTicketRow::responseBreached).count());

		List<Integer> scores = cohort.stream().map(ReportTicketRow::rating).filter(r -> r != null).toList();
		ReportRatingDto rating = new ReportRatingDto(
				scores.isEmpty() ? null : ratio(scores.stream().mapToLong(Integer::longValue).sum(), scores.size(), 2),
				scores.size());

		Collator collator = Collator.getInstance(Locale.forLanguageTag("ru-RU"));
		return new ReportSummaryDto(new ReportPeriodDto(q.start(), q.end(), q.granularity()), cohort.size(), byStatus,
				closed.size(), avgResolution(cohort), avgFirstResponse(cohort), sla, rating,
				byCategory(cohort, collator), byPriority(cohort, collator), byAssignee(cohort, collator),
				timeline(q, cohort, closedAtInPeriod, zone));
	}

	private static List<CategoryReportRowDto> byCategory(List<ReportTicketRow> cohort, Collator collator) {
		return groupBy(cohort, ReportTicketRow::rootCategoryId).entrySet().stream().map(group -> {
			List<ReportTicketRow> rows = group.getValue();
			String name = group.getKey() == null ? NO_CATEGORY : rows.get(0).rootCategoryName();
			return new CategoryReportRowDto(group.getKey(), name, rows.size(), closedRows(rows).size(),
					avgResolution(rows), resolutionBreaches(rows), avgFirstResponse(rows));
		}).sorted(Comparator.comparingLong(CategoryReportRowDto::total).reversed()
				.thenComparing(CategoryReportRowDto::categoryName, collator)).toList();
	}

	private static List<PriorityReportRowDto> byPriority(List<ReportTicketRow> cohort, Collator collator) {
		return groupBy(cohort, ReportTicketRow::priority).entrySet().stream().map(group -> {
			List<ReportTicketRow> rows = group.getValue();
			return new PriorityReportRowDto(group.getKey(), rows.size(), closedRows(rows).size(), avgResolution(rows),
					resolutionBreaches(rows));
		}).sorted(Comparator.comparingLong(PriorityReportRowDto::total).reversed()
				.thenComparing(row -> TemplateVariables.PRIORITY_LABEL.get(row.priority()), collator)).toList();
	}

	private static List<AssigneeReportRowDto> byAssignee(List<ReportTicketRow> cohort, Collator collator) {
		List<ReportTicketRow> assigned = cohort.stream().filter(row -> row.assigneeId() != null).toList();
		return groupBy(assigned, ReportTicketRow::assigneeId).entrySet().stream().map(group -> {
			List<ReportTicketRow> rows = group.getValue();
			return new AssigneeReportRowDto(group.getKey(), rows.get(0).assigneeName(), rows.size(),
					closedRows(rows).size(), avgResolution(rows), resolutionBreaches(rows));
		}).sorted(Comparator.comparingLong(AssigneeReportRowDto::assigned).reversed()
				.thenComparing(AssigneeReportRowDto::fullName, collator)
				.thenComparingLong(AssigneeReportRowDto::userId)).toList();
	}

	private static List<TimelinePointDto> timeline(ReportQuery q, List<ReportTicketRow> cohort,
			List<Instant> closedAtInPeriod, ZoneId zone) {
		ReportGranularity granularity = q.granularity();
		// значение: [создано, закрыто]
		Map<LocalDate, long[]> counts = new LinkedHashMap<>();
		for (LocalDate b = bucket(q.start(), granularity); !b.isAfter(q.end()); b = next(b, granularity)) {
			counts.put(b, new long[2]);
		}
		cohort.forEach(row -> count(counts, row.createdAt(), granularity, zone, 0));
		closedAtInPeriod.forEach(at -> count(counts, at, granularity, zone, 1));
		return counts.entrySet().stream()
				.map(e -> new TimelinePointDto(e.getKey(), e.getValue()[0], e.getValue()[1]))
				.toList();
	}

	private static void count(Map<LocalDate, long[]> counts, Instant at, ReportGranularity granularity, ZoneId zone,
			int index) {
		long[] value = counts.get(bucket(at.atZone(zone).toLocalDate(), granularity));
		if (value != null) {
			value[index]++;
		}
	}

	private static LocalDate bucket(LocalDate date, ReportGranularity granularity) {
		return switch (granularity) {
			case DAY -> date;
			case WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
			case MONTH -> date.withDayOfMonth(1);
		};
	}

	private static LocalDate next(LocalDate bucket, ReportGranularity granularity) {
		return switch (granularity) {
			case DAY -> bucket.plusDays(1);
			case WEEK -> bucket.plusWeeks(1);
			case MONTH -> bucket.plusMonths(1);
		};
	}

	/** Ключ группы может быть null (без категории). */
	private static <K> Map<K, List<ReportTicketRow>> groupBy(List<ReportTicketRow> rows,
			Function<ReportTicketRow, K> key) {
		Map<K, List<ReportTicketRow>> groups = new LinkedHashMap<>();
		for (ReportTicketRow row : rows) {
			groups.computeIfAbsent(key.apply(row), k -> new ArrayList<>()).add(row);
		}
		return groups;
	}

	private static List<ReportTicketRow> closedRows(List<ReportTicketRow> rows) {
		return rows.stream().filter(row -> row.status() == TicketStatus.CLOSED).toList();
	}

	private static long resolutionBreaches(List<ReportTicketRow> rows) {
		return rows.stream().filter(ReportTicketRow::resolutionBreached).count();
	}

	private static Double avgResolution(List<ReportTicketRow> rows) {
		return meanMinutes(closedRows(rows).stream()
				.filter(row -> row.resolvedAt() != null)
				.map(row -> Duration.between(row.createdAt(), row.resolvedAt()))
				.toList());
	}

	private static Double avgFirstResponse(List<ReportTicketRow> rows) {
		return meanMinutes(rows.stream()
				.filter(row -> row.firstResponseAt() != null)
				.map(row -> Duration.between(row.createdAt(), row.firstResponseAt()))
				.toList());
	}

	private static Double meanMinutes(List<Duration> durations) {
		if (durations.isEmpty()) {
			return null;
		}
		long sumMillis = durations.stream().mapToLong(Duration::toMillis).sum();
		return ratio(sumMillis, 60_000L * durations.size(), 1);
	}

	private static double ratio(long dividend, long divisor, int scale) {
		return BigDecimal.valueOf(dividend)
				.divide(BigDecimal.valueOf(divisor), scale, RoundingMode.HALF_UP)
				.doubleValue();
	}
}
