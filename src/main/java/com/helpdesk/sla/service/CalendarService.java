package com.helpdesk.sla.service;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.sla.dto.CalendarExceptionDto;
import com.helpdesk.sla.dto.WorkDayDto;
import com.helpdesk.sla.dto.WorkScheduleDto;
import com.helpdesk.sla.entity.CalendarException;
import com.helpdesk.sla.entity.WorkScheduleDay;
import com.helpdesk.sla.repository.CalendarExceptionRepository;
import com.helpdesk.sla.repository.WorkScheduleRepository;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class CalendarService implements WorkingCalendar {

	private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
	private static final int MAX_DESCRIPTION = 255;

	private record Rule(boolean working, LocalTime start, LocalTime end, LocalTime breakStart, LocalTime breakEnd) {}

	private record Snapshot(Map<Integer, Rule> week, Map<LocalDate, Rule> exceptions) {}

	private final WorkScheduleRepository scheduleRepository;
	private final CalendarExceptionRepository exceptionRepository;
	private final SecurityEventService securityEventService;
	private final Clock clock;
	private final ZoneId zone;

	private final AtomicLong generation = new AtomicLong();
	private volatile Snapshot snapshot;

	public CalendarService(WorkScheduleRepository scheduleRepository, CalendarExceptionRepository exceptionRepository,
			SecurityEventService securityEventService, Clock clock, @Value("${app.timezone}") ZoneId zone) {
		this.scheduleRepository = scheduleRepository;
		this.exceptionRepository = exceptionRepository;
		this.securityEventService = securityEventService;
		this.clock = clock;
		this.zone = zone;
	}

	@Override
	public List<WorkInterval> intervalsFor(LocalDate date) {
		Snapshot current = snapshot();
		Rule rule = current.exceptions().get(date);
		if (rule == null) {
			rule = current.week().get(date.getDayOfWeek().getValue());
		}
		if (rule == null || !rule.working() || rule.start() == null || rule.end() == null) {
			return List.of();
		}
		List<WorkInterval> intervals = rule.breakStart() != null && rule.breakEnd() != null
				? List.of(new WorkInterval(rule.start(), rule.breakStart()),
						new WorkInterval(rule.breakEnd(), rule.end()))
				: List.of(new WorkInterval(rule.start(), rule.end()));
		return intervals.stream().filter(interval -> !interval.from().equals(interval.to())).toList();
	}

	@Transactional(readOnly = true)
	public WorkScheduleDto schedule() {
		return toSchedule(scheduleRepository.findAll());
	}

	@Transactional
	public WorkScheduleDto updateSchedule(AuthUser actor, WorkScheduleDto dto) {
		validateSchedule(dto);
		Map<Integer, WorkScheduleDay> existing = new HashMap<>();
		for (WorkScheduleDay day : scheduleRepository.findAll()) {
			existing.put((int) day.getDayOfWeek(), day);
		}
		List<WorkScheduleDay> updated = new ArrayList<>();
		for (WorkDayDto source : dto.days()) {
			WorkScheduleDay day = existing.get(source.dayOfWeek());
			if (day == null) {
				day = new WorkScheduleDay();
				day.setDayOfWeek(source.dayOfWeek().shortValue());
			}
			boolean working = source.working();
			day.setWorking(working);
			day.setStartTime(working ? source.startTime() : null);
			day.setEndTime(working ? source.endTime() : null);
			day.setBreakStart(working ? source.breakStart() : null);
			day.setBreakEnd(working ? source.breakEnd() : null);
			updated.add(day);
		}
		scheduleRepository.saveAll(updated);
		invalidateAfterCommit();
		audit(actor, "Изменен недельный график");
		return toSchedule(updated);
	}

	@Transactional(readOnly = true)
	public List<CalendarExceptionDto> exceptions(Integer year) {
		int target = year != null ? year : LocalDate.now(clock.withZone(zone)).getYear();
		return exceptionRepository
				.findByExceptionDateBetweenOrderByExceptionDateAsc(LocalDate.of(target, 1, 1),
						LocalDate.of(target, 12, 31))
				.stream()
				.map(CalendarService::toDto)
				.toList();
	}

	@Transactional
	public CalendarExceptionDto putException(AuthUser actor, String date, CalendarExceptionDto dto) {
		List<ApiFieldError> errors = new ArrayList<>();
		LocalDate day = parseDate(date).orElse(null);
		if (day == null) {
			errors.add(new ApiFieldError("date", "Неверная дата"));
		} else if (!day.equals(dto.date())) {
			errors.add(new ApiFieldError("date", "Дата не совпадает с адресом"));
		}
		if (dto.working() == null) {
			errors.add(new ApiFieldError("working", "Укажите тип дня"));
		} else if (dto.working()) {
			validateTimes("", dto.startTime(), dto.endTime(), dto.breakStart(), dto.breakEnd(), errors);
		}
		String description = dto.description() == null ? "" : dto.description().trim();
		if (description.length() > MAX_DESCRIPTION) {
			errors.add(new ApiFieldError("description", "До 255 символов"));
		}
		if (!errors.isEmpty()) {
			throw Problems.validation(errors);
		}
		CalendarException entity = exceptionRepository.findById(day).orElseGet(CalendarException::new);
		boolean working = dto.working();
		entity.setExceptionDate(day);
		entity.setWorking(working);
		entity.setStartTime(working ? dto.startTime() : null);
		entity.setEndTime(working ? dto.endTime() : null);
		entity.setBreakStart(working ? dto.breakStart() : null);
		entity.setBreakEnd(working ? dto.breakEnd() : null);
		entity.setDescription(description.isEmpty() ? null : description);
		exceptionRepository.save(entity);
		invalidateAfterCommit();
		audit(actor, "Исключение календаря " + day);
		return toDto(entity);
	}

	@Transactional
	public void deleteException(AuthUser actor, String date) {
		CalendarException entity = parseDate(date)
				.flatMap(exceptionRepository::findById)
				.orElseThrow(Problems::notFound);
		exceptionRepository.delete(entity);
		invalidateAfterCommit();
		audit(actor, "Удалено исключение календаря " + entity.getExceptionDate());
	}

	public void invalidate() {
		generation.incrementAndGet();
		snapshot = null;
	}

	private void invalidateAfterCommit() {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					invalidate();
				}
			});
		} else {
			invalidate();
		}
	}

	private Snapshot snapshot() {
		Snapshot current = snapshot;
		if (current != null) {
			return current;
		}
		long seen = generation.get();
		Snapshot loaded = load();
		if (generation.get() == seen) {
			snapshot = loaded;
		}
		return loaded;
	}

	private Snapshot load() {
		Map<Integer, Rule> week = new HashMap<>();
		for (WorkScheduleDay d : scheduleRepository.findAll()) {
			week.put((int) d.getDayOfWeek(),
					new Rule(d.isWorking(), d.getStartTime(), d.getEndTime(), d.getBreakStart(), d.getBreakEnd()));
		}
		Map<LocalDate, Rule> exceptions = new HashMap<>();
		for (CalendarException e : exceptionRepository.findAll()) {
			exceptions.put(e.getExceptionDate(),
					new Rule(e.isWorking(), e.getStartTime(), e.getEndTime(), e.getBreakStart(), e.getBreakEnd()));
		}
		return new Snapshot(week, exceptions);
	}

	private void audit(AuthUser actor, String details) {
		securityEventService.record(SecurityEventType.SETTINGS_CHANGED, actor.username(), actor.id(), details);
	}

	private static void validateSchedule(WorkScheduleDto dto) {
		List<WorkDayDto> days = dto.days();
		if (days == null || days.size() != 7 || !coversWeek(days)) {
			throw Problems.validation(List.of(new ApiFieldError("days", "Нужно 7 дней недели")));
		}
		List<ApiFieldError> errors = new ArrayList<>();
		for (int i = 0; i < days.size(); i++) {
			WorkDayDto day = days.get(i);
			String prefix = "days[" + i + "].";
			if (day.working() == null) {
				errors.add(new ApiFieldError(prefix + "working", "Укажите тип дня"));
			} else if (day.working()) {
				validateTimes(prefix, day.startTime(), day.endTime(), day.breakStart(), day.breakEnd(), errors);
			}
		}
		if (!errors.isEmpty()) {
			throw Problems.validation(errors);
		}
		if (days.stream().noneMatch(WorkDayDto::working)) {
			throw Problems.field(HttpStatus.UNPROCESSABLE_CONTENT, "SCHEDULE_NO_WORKING_DAYS",
					"Нужен хотя бы один рабочий день.", "days", "Нужен хотя бы один рабочий день");
		}
	}

	private static boolean coversWeek(List<WorkDayDto> days) {
		Set<Integer> seen = new HashSet<>();
		for (WorkDayDto day : days) {
			if (day == null || day.dayOfWeek() == null || day.dayOfWeek() < 1 || day.dayOfWeek() > 7
					|| !seen.add(day.dayOfWeek())) {
				return false;
			}
		}
		return true;
	}

	private static void validateTimes(String prefix, LocalTime start, LocalTime end, LocalTime breakStart,
			LocalTime breakEnd, List<ApiFieldError> errors) {
		if (start == null) {
			errors.add(new ApiFieldError(prefix + "startTime", "Укажите время"));
		}
		if (end == null) {
			errors.add(new ApiFieldError(prefix + "endTime", "Укажите время"));
		}
		boolean ordered = start != null && end != null && start.isBefore(end);
		if (start != null && end != null && !ordered) {
			errors.add(new ApiFieldError(prefix + "endTime", "Начало раньше конца"));
		}
		if ((breakStart == null) != (breakEnd == null)) {
			errors.add(new ApiFieldError(prefix + "breakStart", "Укажите начало и конец перерыва"));
		} else if (breakStart != null && ordered
				&& (breakStart.isBefore(start) || !breakStart.isBefore(breakEnd) || breakEnd.isAfter(end))) {
			errors.add(new ApiFieldError(prefix + "breakStart", "Перерыв внутри рабочего дня"));
		}
	}

	private static Optional<LocalDate> parseDate(String value) {
		if (!DATE.matcher(value).matches()) {
			return Optional.empty();
		}
		try {
			return Optional.of(LocalDate.parse(value));
		} catch (DateTimeException e) {
			return Optional.empty();
		}
	}

	private static WorkScheduleDto toSchedule(List<WorkScheduleDay> days) {
		return new WorkScheduleDto(days.stream()
				.sorted(Comparator.comparingInt((WorkScheduleDay d) -> d.getDayOfWeek()))
				.map(d -> new WorkDayDto((int) d.getDayOfWeek(), d.isWorking(), d.getStartTime(), d.getEndTime(),
						d.getBreakStart(), d.getBreakEnd()))
				.toList());
	}

	private static CalendarExceptionDto toDto(CalendarException e) {
		return new CalendarExceptionDto(e.getExceptionDate(), e.isWorking(), e.getStartTime(), e.getEndTime(),
				e.getBreakStart(), e.getBreakEnd(), e.getDescription());
	}
}
