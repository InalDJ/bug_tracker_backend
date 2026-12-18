package com.helpdesk.user.dto;

import com.helpdesk.user.entity.UserRole;
import java.time.Instant;
import java.util.List;

public record UserDto(Long id, String username, String fullName, String email, UserRole role, boolean active,
		boolean mustChangePassword, Instant createdAt, Instant lastLoginAt, List<GroupRefDto> groups) {
}
