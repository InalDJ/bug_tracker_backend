package com.helpdesk.sla.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class WorkingTimeCalculator {

	static final int HORIZON_DAYS = 3660;

	private final WorkingCalendar calendar;
	private final ZoneId zone;

	public WorkingTimeCalculator(WorkingCalendar calendar, @Value("${app.timezone}") ZoneId zone) {
		this.calendar = calendar;
		this.zone = zone;
	}

	public Instant addWorkingMinutes(Instant start, long minutes) {
		if (minutes <= 0) {
			throw new IllegalArgumentException("Количество минут должно быть положительным: " + minutes);
		}
		ZonedDateTime t = start.atZone(zone);
		long remaining = minutes * 60; // секунды
		boolean anyWorking = false;
		for (int day = 0; day < HORIZON_DAYS; day++) {
			LocalDate d = t.toLocalDate();
			List<WorkInterval> intervals = calendar.intervalsFor(d);
			anyWorking |= !intervals.isEmpty();
			for (WorkInterval iv : intervals) { // отсортированы
				ZonedDateTime from = d.atTime(iv.from()).atZone(zone);
				ZonedDateTime to = d.atTime(iv.to()).atZone(zone);
				if (!t.isBefore(to)) {
					continue;
				}
				ZonedDateTime s = t.isAfter(from) ? t : from;
				long avail = Duration.between(s, to).getSeconds();
				if (remaining <= avail) {
					return s.plusSeconds(remaining).toInstant();
				}
				remaining -= avail;
			}
			t = d.plusDays(1).atStartOfDay(zone);
		}
		if (!anyWorking) {
			throw new IllegalStateException("Рабочий календарь не содержит рабочего времени");
		}
		// срок за горизонтом ограничивается концом горизонта
		return t.toInstant();
	}

	/** Раздел 10: «то же время через N рабочих дней». */
	public Instant addWorkingDays(Instant start, int days) {
		if (days <= 0) {
			throw new IllegalArgumentException("Количество дней должно быть положительным: " + days);
		}
		ZonedDateTime t = start.atZone(zone);
		LocalDate date = t.toLocalDate();
		LocalTime time = null;
		for (int i = 0; i < HORIZON_DAYS && time == null; i++) {
			for (WorkInterval iv : calendar.intervalsFor(date)) {
				if (t.isBefore(date.atTime(iv.to()).atZone(zone))) {
					ZonedDateTime from = date.atTime(iv.from()).atZone(zone);
					time = t.isAfter(from) ? t.toLocalTime() : iv.from();
					break;
				}
			}
			if (time == null) {
				date = date.plusDays(1);
			}
		}
		if (time == null) {
			throw new IllegalStateException("Рабочий календарь не содержит рабочего времени");
		}
		for (int n = 0; n < days; n++) {
			date = nextWorkingDate(date);
		}
		List<WorkInterval> intervals = calendar.intervalsFor(date);
		LocalTime lo = intervals.get(0).from();
		LocalTime hi = intervals.get(intervals.size() - 1).to();
		LocalTime local = time.isBefore(lo) ? lo : time.isAfter(hi) ? hi : time;
		return date.atTime(local).atZone(zone).toInstant();
	}

	private LocalDate nextWorkingDate(LocalDate date) {
		LocalDate d = date.plusDays(1);
		for (int i = 0; i < HORIZON_DAYS; i++, d = d.plusDays(1)) {
			if (!calendar.intervalsFor(d).isEmpty()) {
				return d;
			}
		}
		throw new IllegalStateException("Рабочий календарь не содержит рабочего времени");
	}
}
