package com.helpdesk.user.dto;

import com.helpdesk.user.entity.UserRole;

public record UserShortDto(Long id, String fullName, UserRole role) {
}
