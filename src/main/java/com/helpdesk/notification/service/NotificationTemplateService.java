package com.helpdesk.notification.service;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.notification.dto.NotificationTemplateDto;
import com.helpdesk.notification.dto.TemplatePreviewResponse;
import com.helpdesk.notification.dto.TemplateUpdateRequest;
import com.helpdesk.notification.entity.NotificationTemplate;
import com.helpdesk.notification.entity.NotificationType;
import com.helpdesk.notification.repository.NotificationTemplateRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Администрирование шаблонов уведомлений. */
@Service
public class NotificationTemplateService {

	private static final int MAX_SUBJECT = 255;
	private static final int MAX_BODY = 10000;

	private final NotificationTemplateRepository repository;
	private final SecurityEventService securityEventService;
	private final Clock clock;

	public NotificationTemplateService(NotificationTemplateRepository repository,
			SecurityEventService securityEventService, Clock clock) {
		this.repository = repository;
		this.securityEventService = securityEventService;
		this.clock = clock;
	}

	private record Found(NotificationType type, NotificationTemplate template) {
	}

	@Transactional(readOnly = true)
	public List<NotificationTemplateDto> list() {
		Map<String, NotificationTemplate> templates = repository.findAll().stream()
				.collect(Collectors.toMap(NotificationTemplate::getCode, Function.identity()));
		return Arrays.stream(NotificationType.values())
				.map(type -> templates.containsKey(type.name()) ? dto(type, templates.get(type.name())) : null)
				.filter(Objects::nonNull)
				.toList();
	}

	@Transactional
	public NotificationTemplateDto update(AuthUser actor, String code, TemplateUpdateRequest request) {
		Found found = find(code);
		TemplateUpdateRequest valid = validate(found.type(), request);
		NotificationTemplate template = found.template();
		template.setSubject(valid.subject());
		template.setBody(valid.body());
		template.setEnabled(valid.enabled());
		template.setUpdatedAt(clock.instant());
		template.setUpdatedBy(actor.id());
		securityEventService.record(SecurityEventType.SETTINGS_CHANGED, actor.username(), actor.id(),
				"Изменен шаблон " + code);
		return dto(found.type(), template);
	}

	@Transactional(readOnly = true)
	public TemplatePreviewResponse preview(String code, TemplateUpdateRequest request) {
		TemplateUpdateRequest valid = validate(find(code).type(), request);
		return new TemplatePreviewResponse(TemplateRenderer.render(valid.subject(), TemplateVariables.SAMPLE),
				TemplateRenderer.render(valid.body(), TemplateVariables.SAMPLE));
	}

	private Found find(String code) {
		NotificationType type = Arrays.stream(NotificationType.values())
				.filter(value -> value.name().equals(code))
				.findFirst()
				.orElseThrow(Problems::notFound);
		return new Found(type, repository.findById(code).orElseThrow(Problems::notFound));
	}

	/** Возвращает запрос с обрезанной по краям темой. */
	private static TemplateUpdateRequest validate(NotificationType type, TemplateUpdateRequest request) {
		String subject = request.subject() == null ? "" : request.subject().strip();
		String body = request.body() == null ? "" : request.body();
		List<ApiFieldError> errors = new ArrayList<>();
		if (subject.isEmpty() || subject.length() > MAX_SUBJECT) {
			errors.add(new ApiFieldError("subject", "Тема: от 1 до 255 символов"));
		}
		if (body.isEmpty() || body.length() > MAX_BODY) {
			errors.add(new ApiFieldError("body", "Текст: от 1 до 10000 символов"));
		}
		if (request.enabled() == null) {
			errors.add(new ApiFieldError("enabled", "Укажите статус"));
		}
		if (!errors.isEmpty()) {
			throw Problems.validation(errors);
		}
		List<ApiFieldError> unknown = new ArrayList<>();
		checkVariables(unknown, "subject", subject, type);
		checkVariables(unknown, "body", body, type);
		if (!unknown.isEmpty()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "UNKNOWN_TEMPLATE_VARIABLE",
					"Шаблон содержит неизвестные переменные.", unknown);
		}
		return new TemplateUpdateRequest(subject, body, request.enabled());
	}

	private static void checkVariables(List<ApiFieldError> errors, String field, String text, NotificationType type) {
		List<String> names = TemplateRenderer.unknownVariables(text, type.variables());
		if (!names.isEmpty()) {
			errors.add(new ApiFieldError(field, "Неизвестные переменные: "
					+ names.stream().map(name -> "{{" + name + "}}").collect(Collectors.joining(", "))));
		}
	}

	private static NotificationTemplateDto dto(NotificationType type, NotificationTemplate template) {
		return new NotificationTemplateDto(type, template.getName(), template.getSubject(), template.getBody(),
				template.isEnabled(), type.variables(), template.getUpdatedAt());
	}
}
