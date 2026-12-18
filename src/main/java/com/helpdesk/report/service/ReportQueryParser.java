package com.helpdesk.report.service;

import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.report.dto.ReportGranularity;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** Разбор параметров отчетов (contract-appendix.md, раздел Д). */
public final class ReportQueryParser {

	public static final int MAX_PERIOD_DAYS = 731;
	public static final int DAY_GRANULARITY_MAX_DAYS = 62;

	private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
	private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("uuuu-MM-dd")
			.withResolverStyle(ResolverStyle.STRICT);

	private ReportQueryParser() {
	}

	public static ReportQuery parseMain(String start, String end, String granularity) {
		ReportQuery period = period("start", start, "end", end, null);
		return new ReportQuery(period.start(), period.end(), granularity(granularity, period.days()));
	}

	public static ReportQuery parseCompare(String compareStart, String compareEnd, ReportGranularity mainGranularity) {
		return period("compareStart", compareStart, "compareEnd", compareEnd, mainGranularity);
	}

	private static ReportQuery period(String startField, String startValue, String endField, String endValue,
			ReportGranularity granularity) {
		LocalDate start = date(startValue);
		LocalDate end = date(endValue);
		if (start == null || end == null) {
			String message = "Укажите дату в формате ГГГГ-ММ-ДД";
			List<ApiFieldError> errors = new ArrayList<>();
			if (start == null) {
				errors.add(new ApiFieldError(startField, message));
			}
			if (end == null) {
				errors.add(new ApiFieldError(endField, message));
			}
			throw Problems.validation(errors);
		}
		if (start.isAfter(end)) {
			throw invalid(endField, "Дата окончания раньше даты начала");
		}
		ReportQuery query = new ReportQuery(start, end, granularity);
		if (query.days() > MAX_PERIOD_DAYS) {
			throw invalid(endField, "Период не больше 731 дня");
		}
		return query;
	}

	private static LocalDate date(String value) {
		if (value == null || !DATE.matcher(value).matches()) {
			return null;
		}
		try {
			return LocalDate.parse(value, FORMAT);
		} catch (DateTimeParseException e) {
			return null;
		}
	}

	private static ReportGranularity granularity(String value, long days) {
		if (value == null) {
			return days <= DAY_GRANULARITY_MAX_DAYS ? ReportGranularity.DAY : ReportGranularity.WEEK;
		}
		return Arrays.stream(ReportGranularity.values())
				.filter(granularity -> granularity.name().equals(value))
				.findFirst()
				.orElseThrow(() -> invalid("granularity", "Недопустимый шаг"));
	}

	private static RuntimeException invalid(String field, String message) {
		return Problems.validation(List.of(new ApiFieldError(field, message)));
	}
}
