package com.helpdesk.notification.dto;

import com.helpdesk.notification.entity.NotificationType;
import java.time.Instant;
import java.util.List;

public record NotificationTemplateDto(NotificationType code, String name, String subject, String body, boolean enabled,
		List<String> variables, Instant updatedAt) {
}
