package com.helpdesk;

import com.helpdesk.user.entity.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class SecurityRulesIT extends IntegrationTestBase {

	@Test
	void anonymousIsUnauthorized() {
		client.get().uri("/api/tickets").exchange().expectStatus().isUnauthorized()
				.expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"helpdesk\"");
	}

	@Test
	void rolesAreRestricted() {
		forbidden(UserRole.ANALYST, "/api/tickets");
		forbidden(UserRole.OPERATOR, "/api/reports/summary?from=2026-01-01&to=2026-01-31");
		forbidden(UserRole.EXECUTOR, "/api/admin/users");
	}

	@Test
	void notificationPathsAreRestricted() {
		forbidden(UserRole.ANALYST, "/api/notifications");
		forbidden(UserRole.OPERATOR, "/api/admin/email-outbox");
	}

	@Test
	void attachmentPathsAreRestricted() {
		forbidden(UserRole.ANALYST, "/api/attachments/1/content");
	}

	private void forbidden(UserRole role, String uri) {
		String token = bearer(createUser("it-" + role.name().toLowerCase(java.util.Locale.ROOT), role,
				"Secret2026", false));
		client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange().expectStatus().isForbidden();
	}
}
