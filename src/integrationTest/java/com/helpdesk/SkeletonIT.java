package com.helpdesk;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.user.entity.UserRole;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class SkeletonIT extends IntegrationTestBase {

	@Test
	void healthIsUp() {
		client.get().uri("/actuator/health")
				.exchange()
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.status").isEqualTo("UP");
	}

	@Test
	void migrationsAreApplied() {
		List<String> versions = jdbc.queryForList(
				"SELECT version FROM flyway_schema_history WHERE success", String.class);
		assertThat(versions).contains("1", "2", "3", "4", "5", "6", "7", "8", "9");
	}

	@Test
	void unknownPathReturnsProblemWithTraceId() {
		var user = createUser("skeleton", UserRole.REQUESTER, "Secret2026", false);

		client.get().uri("/api/does-not-exist")
				.header("Authorization", bearer(user))
				.header("X-Request-Id", "it-123")
				.exchange()
				.expectStatus().isNotFound()
				.expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.expectHeader().valueEquals("X-Request-Id", "it-123")
				.expectBody()
				.jsonPath("$.code").isEqualTo("NOT_FOUND")
				.jsonPath("$.traceId").isEqualTo("it-123");
	}
}
