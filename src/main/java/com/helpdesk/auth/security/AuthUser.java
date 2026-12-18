package com.helpdesk.auth.security;

import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import org.springframework.security.core.AuthenticatedPrincipal;

public record AuthUser(Long id, String username, UserRole role, boolean mustChangePassword)
		implements AuthenticatedPrincipal {

	public static AuthUser from(User user) {
		return new AuthUser(user.getId(), user.getUsername(), user.getRole(), user.isMustChangePassword());
	}

	@Override
	public String getName() {
		return username;
	}
}
