package com.helpdesk.notification.dto;

import com.helpdesk.notification.entity.EmailStatus;
import java.time.Instant;

public record EmailOutboxDto(Long id, String recipientEmail, String subject, EmailStatus status, int attempts,
		String lastError, Instant createdAt, Instant sentAt) {
}
