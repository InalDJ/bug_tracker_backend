package com.helpdesk.user;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.client.RestTestClient;

class UserLookupIT extends IntegrationTestBase {

	private static final String PASSWORD = "Secret2026";

	private String token;
	private long groupId;

	@BeforeEach
	void createUsers() {
		token = bearer(createUser("dispatcher", UserRole.OPERATOR, PASSWORD, false));
		User viktor = createUser("viktor", UserRole.EXECUTOR, PASSWORD, false);
		createUser("boris", UserRole.EXECUTOR, PASSWORD, false);
		User anna = createUser("anna", UserRole.EXECUTOR, PASSWORD, false);
		createUser("zoya", UserRole.REQUESTER, PASSWORD, false);
		jdbc.update("UPDATE users SET is_active = false WHERE id = ?", viktor.getId());
		jdbc.update("INSERT INTO executor_group (name) VALUES ('Поддержка')");
		groupId = jdbc.queryForObject("SELECT id FROM executor_group", Long.class);
		jdbc.update("INSERT INTO user_group (user_id, group_id) VALUES (?, ?), (?, ?)",
				anna.getId(), groupId, viktor.getId(), groupId);
	}

	@Test
	void filterByRole() {
		get("/api/users?role=EXECUTOR").expectStatus().isOk()
				.expectBody()
				.jsonPath("$.length()").isEqualTo(3)
				.jsonPath("$[0].fullName").isEqualTo("anna")
				.jsonPath("$[1].fullName").isEqualTo("boris")
				.jsonPath("$[2].fullName").isEqualTo("viktor");
	}

	@Test
	void filterBySeveralRolesAndActivity() {
		get("/api/users?role=EXECUTOR&role=OPERATOR&active=true").expectStatus().isOk()
				.expectBody()
				.jsonPath("$.length()").isEqualTo(3)
				.jsonPath("$[0].fullName").isEqualTo("anna")
				.jsonPath("$[1].fullName").isEqualTo("boris")
				.jsonPath("$[2].fullName").isEqualTo("dispatcher");
	}

	@Test
	void filterByGroup() {
		get("/api/users?groupId=" + groupId).expectStatus().isOk()
				.expectBody()
				.jsonPath("$.length()").isEqualTo(2)
				.jsonPath("$[0].fullName").isEqualTo("anna")
				.jsonPath("$[0].groupIds[0]").isEqualTo((int) groupId)
				.jsonPath("$[1].fullName").isEqualTo("viktor");
		get("/api/users?groupId=" + groupId + "&active=true").expectStatus().isOk()
				.expectBody().jsonPath("$.length()").isEqualTo(1);
	}

	@Test
	void unknownRole() {
		get("/api/users?role=BOSS").expectStatus().isBadRequest()
				.expectBody().jsonPath("$.code").isEqualTo("MALFORMED_REQUEST");
	}

	private RestTestClient.ResponseSpec get(String uri) {
		return client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}
}
