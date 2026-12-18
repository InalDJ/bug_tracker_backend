package com.helpdesk.admin.service;

import com.helpdesk.admin.dto.SettingsDto;
import com.helpdesk.admin.entity.AppSetting;
import com.helpdesk.admin.repository.AppSettingRepository;
import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.ticket.entity.TicketPriority;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettingsService {

	private static final String WARNING_THRESHOLD = "sla.warning_threshold_percent";
	private static final String DEFAULT_RESPONSE = "sla.default_response_minutes";
	private static final String DEFAULT_RESOLUTION = "sla.default_resolution_minutes";
	private static final String PRIORITY_FACTOR = "sla.priority_factor.";
	private static final String AUTO_CLOSE_DAYS = "ticket.auto_close_working_days";
	private static final String MAX_ASSIGNMENTS = "routing.max_assignments_per_executor";

	private static final int MAX_MINUTES = 525600;
	private static final BigDecimal MIN_FACTOR = new BigDecimal("0.1");

	private final AppSettingRepository repository;
	private final SecurityEventService securityEventService;
	private final Clock clock;
	private final int defaultMaxAssignments;
	private final String timezone;

	public SettingsService(AppSettingRepository repository, SecurityEventService securityEventService, Clock clock,
			@Value("${app.routing.max-assignments}") int defaultMaxAssignments,
			@Value("${app.timezone}") String timezone) {
		this.repository = repository;
		this.securityEventService = securityEventService;
		this.clock = clock;
		this.defaultMaxAssignments = defaultMaxAssignments;
		this.timezone = timezone;
	}

	public int warningThresholdPercent() {
		return intValue(values(), WARNING_THRESHOLD);
	}

	public int defaultResponseMinutes() {
		return intValue(values(), DEFAULT_RESPONSE);
	}

	public int defaultResolutionMinutes() {
		return intValue(values(), DEFAULT_RESOLUTION);
	}

	public BigDecimal priorityFactor(TicketPriority priority) {
		return factor(values(), priority);
	}

	public int autoCloseWorkingDays() {
		return intValue(values(), AUTO_CLOSE_DAYS);
	}

	public int maxAssignmentsPerExecutor() {
		return maxAssignments(values());
	}

	@Transactional(readOnly = true)
	public SettingsDto get() {
		Map<String, String> values = values();
		Map<String, BigDecimal> factors = new LinkedHashMap<>();
		for (TicketPriority priority : TicketPriority.values()) {
			factors.put(priority.name(), factor(values, priority));
		}
		return new SettingsDto(intValue(values, WARNING_THRESHOLD), intValue(values, DEFAULT_RESPONSE),
				intValue(values, DEFAULT_RESOLUTION), factors, intValue(values, AUTO_CLOSE_DAYS),
				maxAssignments(values), timezone);
	}

	@Transactional
	public SettingsDto update(AuthUser actor, SettingsDto dto) {
		validate(dto);
		Map<String, String> updated = new LinkedHashMap<>();
		updated.put(WARNING_THRESHOLD, String.valueOf(dto.slaWarningThresholdPercent()));
		updated.put(DEFAULT_RESPONSE, String.valueOf(dto.slaDefaultResponseMinutes()));
		updated.put(DEFAULT_RESOLUTION, String.valueOf(dto.slaDefaultResolutionMinutes()));
		for (TicketPriority priority : TicketPriority.values()) {
			updated.put(PRIORITY_FACTOR + priority.name(),
					dto.priorityFactors().get(priority.name()).setScale(1, RoundingMode.UNNECESSARY).toPlainString());
		}
		updated.put(AUTO_CLOSE_DAYS, String.valueOf(dto.autoCloseWorkingDays()));
		updated.put(MAX_ASSIGNMENTS, String.valueOf(dto.maxAssignmentsPerExecutor()));

		Map<String, AppSetting> existing = new HashMap<>();
		for (AppSetting setting : repository.findAll()) {
			existing.put(setting.getSettingKey(), setting);
		}
		Instant now = clock.instant();
		List<AppSetting> settings = new ArrayList<>();
		updated.forEach((key, value) -> {
			AppSetting setting = existing.get(key);
			if (setting == null) {
				setting = new AppSetting();
				setting.setSettingKey(key);
			}
			setting.setValue(value);
			setting.setUpdatedAt(now);
			setting.setUpdatedBy(actor.id());
			settings.add(setting);
		});
		repository.saveAll(settings);
		securityEventService.record(SecurityEventType.SETTINGS_CHANGED, actor.username(), actor.id(),
				"Изменены параметры SLA");
		return get();
	}

	private Map<String, String> values() {
		Map<String, String> values = new HashMap<>();
		for (AppSetting setting : repository.findAll()) {
			values.put(setting.getSettingKey(), setting.getValue());
		}
		return values;
	}

	private int maxAssignments(Map<String, String> values) {
		String value = values.get(MAX_ASSIGNMENTS);
		return value == null ? defaultMaxAssignments : Integer.parseInt(value);
	}

	private static int intValue(Map<String, String> values, String key) {
		return Integer.parseInt(required(values, key));
	}

	private static BigDecimal factor(Map<String, String> values, TicketPriority priority) {
		return new BigDecimal(required(values, PRIORITY_FACTOR + priority.name()));
	}

	private static String required(Map<String, String> values, String key) {
		String value = values.get(key);
		if (value == null) {
			throw new IllegalStateException("Настройка не найдена: " + key);
		}
		return value;
	}

	private static void validate(SettingsDto dto) {
		List<ApiFieldError> errors = new ArrayList<>();
		if (!within(dto.slaWarningThresholdPercent(), 50, 95)) {
			errors.add(new ApiFieldError("slaWarningThresholdPercent", "От 50 до 95"));
		}
		Integer response = dto.slaDefaultResponseMinutes();
		Integer resolution = dto.slaDefaultResolutionMinutes();
		if (!within(response, 1, MAX_MINUTES)) {
			errors.add(new ApiFieldError("slaDefaultResponseMinutes", "От 1 минуты до 365 дней"));
		}
		if (!within(resolution, 1, MAX_MINUTES)) {
			errors.add(new ApiFieldError("slaDefaultResolutionMinutes", "От 1 минуты до 365 дней"));
		}
		if (within(response, 1, MAX_MINUTES) && within(resolution, 1, MAX_MINUTES) && resolution < response) {
			errors.add(new ApiFieldError("slaDefaultResolutionMinutes", "Норматив решения не меньше норматива реакции"));
		}
		Map<String, BigDecimal> factors = dto.priorityFactors() == null ? Map.of() : dto.priorityFactors();
		for (TicketPriority priority : TicketPriority.values()) {
			if (!validFactor(factors.get(priority.name()))) {
				errors.add(new ApiFieldError("priorityFactors." + priority.name(), "От 0,1 до 10 с шагом 0,1"));
			}
		}
		List<String> known = Arrays.stream(TicketPriority.values()).map(Enum::name).toList();
		if (factors.keySet().stream().anyMatch(key -> !known.contains(key))) {
			errors.add(new ApiFieldError("priorityFactors", "Неизвестный приоритет"));
		}
		if (!within(dto.autoCloseWorkingDays(), 1, 30)) {
			errors.add(new ApiFieldError("autoCloseWorkingDays", "От 1 до 30"));
		}
		if (!within(dto.maxAssignmentsPerExecutor(), 1, 1000)) {
			errors.add(new ApiFieldError("maxAssignmentsPerExecutor", "От 1 до 1000"));
		}
		if (!errors.isEmpty()) {
			throw Problems.validation(errors);
		}
	}

	private static boolean within(Integer value, int min, int max) {
		return value != null && value >= min && value <= max;
	}

	private static boolean validFactor(BigDecimal factor) {
		return factor != null && factor.compareTo(MIN_FACTOR) >= 0 && factor.compareTo(BigDecimal.TEN) <= 0
				&& factor.multiply(BigDecimal.TEN).stripTrailingZeros().scale() <= 0;
	}
}
