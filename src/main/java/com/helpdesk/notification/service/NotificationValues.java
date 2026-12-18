package com.helpdesk.notification.service;

import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.catalog.repository.ExecutorGroupRepository;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.service.TicketMapper;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.repository.UserRepository;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Значения переменных шаблонов (приложение Ж). */
@Component
public class NotificationValues {

	private final UserRepository userRepository;
	private final ExecutorGroupRepository groupRepository;
	private final TicketMapper mapper;
	private final String baseUrl;
	private final ZoneId zone;

	public NotificationValues(UserRepository userRepository, ExecutorGroupRepository groupRepository,
			TicketMapper mapper, @Value("${app.base-url}") String baseUrl, @Value("${app.timezone}") ZoneId zone) {
		this.userRepository = userRepository;
		this.groupRepository = groupRepository;
		this.mapper = mapper;
		if (baseUrl.isBlank() || !baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
			throw new IllegalStateException("APP_BASE_URL должен быть абсолютным URL");
		}
		this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
		this.zone = zone;
	}

	public Map<String, String> forTicket(Ticket t) {
		String assigneeName = userName(t.getAssigneeId());
		String groupName = t.getGroupId() == null ? null
				: groupRepository.findById(t.getGroupId()).map(ExecutorGroup::getName).orElse(null);
		String routingResult = t.getCategoryId() == null ? "не выполнена: нет категории"
				: "не выполнена: нет подходящих исполнителей";
		if (groupName != null) {
			routingResult = "назначено группе «" + groupName + "», исполнитель "
					+ Objects.requireNonNullElse(assigneeName, "не найден");
		}

		Map<String, String> values = empty();
		values.put("ticketNumber", t.getNumber());
		values.put("title", t.getTitle());
		values.put("requesterName", Objects.requireNonNullElse(userName(t.getRequesterId()), ""));
		values.put("createdAt", format(t.getCreatedAt()));
		values.put("responseDueAt", format(t.getResponseDueAt()));
		values.put("resolutionDueAt", format(t.getResolutionDueAt()));
		values.put("category", Objects.requireNonNullElse(mapper.categoryPath(t.getCategoryId()), "Без категории"));
		values.put("priority", TemplateVariables.PRIORITY_LABEL.get(t.getPriority()));
		values.put("status", TemplateVariables.STATUS_LABEL.get(t.getStatus()));
		values.put("assigneeName", Objects.requireNonNullElse(assigneeName, "Не назначен"));
		values.put("groupName", Objects.requireNonNullElse(groupName, "-"));
		values.put("resolution", Objects.requireNonNullElse(t.getResolution(), ""));
		values.put("ticketUrl", baseUrl + "/tickets/" + t.getId());
		values.put("routingResult", routingResult);
		return values;
	}

	/** Все переменные с пустыми значениями. */
	public Map<String, String> empty() {
		Map<String, String> values = new LinkedHashMap<>();
		TemplateVariables.EMPTY_KEYS.forEach(key -> values.put(key, ""));
		return values;
	}

	public String format(Instant instant) {
		return TemplateVariables.DATE_TIME.format(instant.atZone(zone));
	}

	private String userName(Long userId) {
		return userId == null ? null : userRepository.findById(userId).map(User::getFullName).orElse(null);
	}
}
