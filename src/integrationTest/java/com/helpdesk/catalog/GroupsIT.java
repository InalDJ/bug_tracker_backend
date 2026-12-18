package com.helpdesk.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.catalog.dto.GroupUpsertRequest;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

class GroupsIT extends IntegrationTestBase {

	private static final String PASSWORD = "Secret2026";
	private static final String PUBLIC = "/api/groups";
	private static final String ADMIN = "/api/admin/groups";

	private String adminToken;
	private User executor;

	@BeforeEach
	void createUsers() {
		adminToken = bearer(createUser("boss", UserRole.ADMIN, PASSWORD, false));
		executor = createUser("exec", UserRole.EXECUTOR, PASSWORD, false);
	}

	@Test
	void createGroup() {
		post(new GroupUpsertRequest("Поддержка", List.of(executor.getId()), List.of(1L)))
				.expectStatus().isCreated()
				.expectBody()
				.jsonPath("$.members[0].role").isEqualTo("EXECUTOR")
				.jsonPath("$.categoryIds[0]").isEqualTo(1);

		post(new GroupUpsertRequest("поддержка", List.of(), List.of()))
				.expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("GROUP_NAME_TAKEN");
		assertThat(securityEvents("SETTINGS_CHANGED")).isEqualTo(1);
	}

	@Test
	void onlyExecutorsAsMembers() {
		User operator = createUser("oper", UserRole.OPERATOR, PASSWORD, false);

		post(new GroupUpsertRequest("Поддержка", List.of(operator.getId()), List.of()))
				.expectStatus().isEqualTo(422)
				.expectBody()
				.jsonPath("$.code").isEqualTo("MEMBER_NOT_EXECUTOR")
				.jsonPath("$.errors[0].field").isEqualTo("memberIds");
	}

	@Test
	void publicListAccess() {
		get(bearer(createUser("oper", UserRole.OPERATOR, PASSWORD, false))).expectStatus().isOk();
		get(bearer(executor)).expectStatus().isOk();
		get(bearer(createUser("client", UserRole.REQUESTER, PASSWORD, false))).expectStatus().isForbidden();
	}

	@Test
	void groupWithOpenTicketsIsNotDeleted() {
		post(new GroupUpsertRequest("Поддержка", List.of(executor.getId()), List.of()))
				.expectStatus().isCreated();
		long groupId = jdbc.queryForObject("SELECT id FROM executor_group WHERE name = ?", Long.class, "Поддержка");
		jdbc.update("INSERT INTO ticket (number, title, description, status, requester_id, assigned_group_id, "
				+ "created_at, updated_at, response_due_at, response_warning_at, resolution_due_at, "
				+ "resolution_warning_at) VALUES ('T-1', 'Тестовая заявка', 'Описание', 'IN_PROGRESS', ?, ?, "
				+ "now(), now(), now(), now(), now(), now())", executor.getId(), groupId);

		delete(groupId).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("GROUP_IN_USE");

		jdbc.update("UPDATE ticket SET status = 'CLOSED', closed_at = now()");

		delete(groupId).expectStatus().isNoContent();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ticket WHERE assigned_group_id IS NULL", Integer.class))
				.isEqualTo(1);
	}

	private RestTestClient.ResponseSpec get(String token) {
		return client.get().uri(PUBLIC).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private RestTestClient.ResponseSpec post(Object body) {
		return client.post().uri(ADMIN)
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.exchange();
	}

	private RestTestClient.ResponseSpec delete(long groupId) {
		return client.delete().uri(ADMIN + "/" + groupId).header(HttpHeaders.AUTHORIZATION, adminToken).exchange();
	}
}
