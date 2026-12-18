package com.helpdesk.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.catalog.dto.CategoryUpsertRequest;
import com.helpdesk.catalog.dto.GroupUpsertRequest;
import com.helpdesk.user.entity.UserRole;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

class CategoriesIT extends IntegrationTestBase {

	private static final String PASSWORD = "Secret2026";
	private static final String PUBLIC = "/api/categories";
	private static final String ADMIN = "/api/admin/categories";

	private String adminToken;

	@BeforeEach
	void createAdmin() {
		adminToken = bearer(createUser("boss", UserRole.ADMIN, PASSWORD, false));
	}

	@Test
	void publicTree() {
		get(PUBLIC, bearer(createUser("client", UserRole.REQUESTER, PASSWORD, false))).expectStatus().isOk()
				.expectBody()
				.jsonPath("$.length()").isEqualTo(5)
				.jsonPath("$[0].name").isEqualTo("Программные сбои (AutoCAD, Autodesk Revit, ЛИРА-САПР, 1С)")
				.jsonPath("$[1].name").isEqualTo("Прочие обращения");
		get(PUBLIC, bearer(createUser("analyst", UserRole.ANALYST, PASSWORD, false))).expectStatus().isForbidden();
	}

	@Test
	void subcategoryInheritsSlaAndDepthIsLimited() {
		post(ADMIN, child("Лицензии", 1L)).expectStatus().isCreated()
				.expectBody()
				.jsonPath("$.effectiveSlaResponseMinutes").isEqualTo(120)
				.jsonPath("$.effectiveSlaResolutionMinutes").isEqualTo(480);

		post(ADMIN, child("Третий уровень", categoryId("Лицензии"))).expectStatus().isEqualTo(422)
				.expectBody()
				.jsonPath("$.code").isEqualTo("CATEGORY_DEPTH_EXCEEDED")
				.jsonPath("$.errors[0].field").isEqualTo("parentId");

		post(ADMIN, child("ЛИЦЕНЗИИ", 1L)).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("CATEGORY_NAME_TAKEN");

		delete(ADMIN + "/1").expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("CATEGORY_IN_USE");
		assertThat(securityEvents("SETTINGS_CHANGED")).isEqualTo(1);
	}

	@Test
	void deleteLeafLinkedToGroup() {
		post(ADMIN, child("Лицензии", 1L)).expectStatus().isCreated();
		long leafId = categoryId("Лицензии");
		post("/api/admin/groups", new GroupUpsertRequest("Поддержка", List.of(), List.of(leafId)))
				.expectStatus().isCreated();

		delete(ADMIN + "/" + leafId).expectStatus().isNoContent();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM category_group", Integer.class)).isZero();
	}

	@Test
	void inactiveLeafIsHiddenFromPublicTree() {
		post(ADMIN, child("Лицензии", 1L)).expectStatus().isCreated();
		put(ADMIN + "/" + categoryId("Лицензии"),
				new CategoryUpsertRequest("Лицензии", 1L, null, null, null, false))
				.expectStatus().isOk();

		assertThat(body(PUBLIC)).doesNotContain("Лицензии");
		assertThat(body(ADMIN)).contains("Лицензии");
	}

	private static CategoryUpsertRequest child(String name, long parentId) {
		return new CategoryUpsertRequest(name, parentId, null, null, null, true);
	}

	private long categoryId(String name) {
		return jdbc.queryForObject("SELECT id FROM category WHERE name = ?", Long.class, name);
	}

	private String body(String uri) {
		return get(uri, adminToken).expectStatus().isOk()
				.expectBody(String.class)
				.returnResult()
				.getResponseBody();
	}

	private RestTestClient.ResponseSpec get(String uri, String token) {
		return client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private RestTestClient.ResponseSpec post(String uri, Object body) {
		return client.post().uri(uri)
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.exchange();
	}

	private RestTestClient.ResponseSpec put(String uri, Object body) {
		return client.put().uri(uri)
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.exchange();
	}

	private RestTestClient.ResponseSpec delete(String uri) {
		return client.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, adminToken).exchange();
	}
}
