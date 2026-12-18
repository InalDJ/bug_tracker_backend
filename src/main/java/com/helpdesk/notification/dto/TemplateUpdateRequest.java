package com.helpdesk.notification.dto;

public record TemplateUpdateRequest(String subject, String body, Boolean enabled) {
}
