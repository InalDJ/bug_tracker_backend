package com.helpdesk.audit.dto;

import com.helpdesk.audit.entity.SecurityEventType;
import java.time.Instant;

public record SecurityEventDto(Long id, SecurityEventType type, String username, String ip, String method, String path,
		String details, Instant createdAt) {
}
