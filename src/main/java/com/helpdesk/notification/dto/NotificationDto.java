package com.helpdesk.notification.dto;

import com.helpdesk.notification.entity.NotificationType;
import java.time.Instant;

public record NotificationDto(Long id, NotificationType type, String title, String body, Long ticketId,
		String ticketNumber, Instant createdAt, Instant readAt) {
}
