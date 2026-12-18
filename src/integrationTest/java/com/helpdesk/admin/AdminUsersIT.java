package com.helpdesk.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.auth.dto.LoginRequest;
import com.helpdesk.auth.dto.LoginResponse;
import com.helpdesk.ticket.dto.AssignRequest;
import com.helpdesk.ticket.dto.ChangeStatusRequest;
import com.helpdesk.ticket.dto.TicketCreateRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.dto.PasswordResetResponse;
import com.helpdesk.user.dto.UserCreateRequest;
import com.helpdesk.user.dto.UserCreatedResponse;
import com.helpdesk.user.dto.UserUpdateRequest;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

class AdminUsersIT extends IntegrationTestBase {

	private static final String PASSWORD = "Secret2026";

	private User admin;
	private String adminToken;

	@BeforeEach
	void createAdmin() {
		admin = createUser("boss", UserRole.ADMIN, PASSWORD, false);
		adminToken = bearer(admin);
	}

	@Test
	void accessIsRestricted() {
		client.get().uri("/api/admin/users").exchange().expectStatus().isUnauthorized();

		get("/api/admin/users", bearer(createUser("oper", UserRole.OPERATOR, PASSWORD, false)))
				.expectStatus().isForbidden();

		assertThat(securityEvents("ACCESS_DENIED")).isEqualTo(1);
	}

	@Test
	void createWithTemporaryPassword() {
		UserCreatedResponse created = create(request("petrov", "petrov@helpdesk.local", UserRole.REQUESTER, List.of()))
				.expectStatus().isCreated()
				.expectBody(UserCreatedResponse.class).returnResult().getResponseBody();

		LoginResponse login = client.post().uri("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.body(new LoginRequest("petrov", created.temporaryPassword()))
				.exchange().expectStatus().isOk()
				.expectBody(LoginResponse.class).returnResult().getResponseBody();

		assertThat(login.user().mustChangePassword()).isTrue();
		assertThat(securityEvents("USER_CREATED")).isEqualTo(1);
	}

	@Test
	void takenUsernameAndEmail() {
		create(request("BOSS", "other@helpdesk.local", UserRole.REQUESTER, List.of()))
				.expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("USERNAME_TAKEN");
		create(request("other", "BOSS@helpdesk.local", UserRole.REQUESTER, List.of()))
				.expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("EMAIL_TAKEN");
	}

	@Test
	void groups() {
		Long groupId = jdbc.queryForObject(
				"INSERT INTO executor_group(name) VALUES ('Сеть') RETURNING id", Long.class);

		create(request("exec", "exec@helpdesk.local", UserRole.EXECUTOR, List.of(groupId)))
				.expectStatus().isCreated()
				.expectBody().jsonPath("$.user.groups[0].name").isEqualTo("Сеть");
		create(request("req", "req@helpdesk.local", UserRole.REQUESTER, List.of(groupId)))
				.expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.code").isEqualTo("MEMBER_NOT_EXECUTOR");
	}

	@Test
	void lastAdmin() {
		update(admin.getId(), new UserUpdateRequest("boss", "boss@helpdesk.local", UserRole.ADMIN, List.of(), false))
				.expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.code").isEqualTo("LAST_ADMIN");

		// Снятие второго администратора проходит под блокировкой строк
		User second = createUser("second", UserRole.ADMIN, PASSWORD, false);
		update(second.getId(),
				new UserUpdateRequest("second", "second@helpdesk.local", UserRole.OPERATOR, List.of(), true))
				.expectStatus().isOk();
	}

	@Test
	void deactivationRevokesToken() {
		User user = createUser("oper", UserRole.OPERATOR, PASSWORD, false);
		String token = bearer(user);

		update(user.getId(), new UserUpdateRequest("oper", "oper@helpdesk.local", UserRole.OPERATOR, List.of(), false))
				.expectStatus().isOk();

		get("/api/auth/me", token).expectStatus().isUnauthorized();
		assertThat(securityEvents("USER_UPDATED")).isEqualTo(1);
	}

	@Test
	void deactivationUnassignsOpenTickets() {
		User executor = createUser("exec", UserRole.EXECUTOR, PASSWORD, false);
		Long open = assignedTicket(executor);
		Long closed = assignedTicket(executor);
		changeStatus(closed, TicketStatus.IN_PROGRESS, null);
		changeStatus(closed, TicketStatus.RESOLVED, "Готово");
		changeStatus(closed, TicketStatus.CLOSED, null);

		update(executor.getId(),
				new UserUpdateRequest("exec", "exec@helpdesk.local", UserRole.EXECUTOR, List.of(), false))
				.expectStatus().isOk();

		assertThat(assigneeId(open)).isNull();
		assertThat(assigneeId(closed)).isEqualTo(executor.getId());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ticket_event WHERE ticket_id = ? "
				+ "AND type = 'ASSIGNEE_CHANGED' AND actor_id = ? AND old_value = 'exec' AND new_value IS NULL",
				Integer.class, open, admin.getId())).isEqualTo(1);
	}

	private Long assignedTicket(User assignee) {
		Long id = client.post().uri("/api/tickets")
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new TicketCreateRequest("Нет сети", "Пропало соединение", null, null))
				.exchange().expectStatus().isCreated()
				.expectBody(TicketDto.class).returnResult().getResponseBody().id();
		client.patch().uri("/api/tickets/{id}/assignee", id)
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new AssignRequest(assignee.getId(), null, null))
				.exchange().expectStatus().isOk();
		return id;
	}

	private void changeStatus(Long id, TicketStatus status, String resolution) {
		client.patch().uri("/api/tickets/{id}/status", id)
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new ChangeStatusRequest(status, null, resolution, null))
				.exchange().expectStatus().isOk();
	}

	private Long assigneeId(Long ticketId) {
		return jdbc.queryForObject("SELECT assignee_id FROM ticket WHERE id = ?", Long.class, ticketId);
	}

	@Test
	void resetPasswordRevokesToken() {
		User user = createUser("oper", UserRole.OPERATOR, PASSWORD, false);
		String token = bearer(user);

		PasswordResetResponse response = client.post().uri("/api/admin/users/{id}/reset-password", user.getId())
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.exchange().expectStatus().isOk()
				.expectBody(PasswordResetResponse.class).returnResult().getResponseBody();

		assertThat(response.temporaryPassword()).hasSize(12);
		get("/api/auth/me", token).expectStatus().isUnauthorized();
		assertThat(securityEvents("PASSWORD_RESET")).isEqualTo(1);
	}

	@Test
	void filtersAndPaging() {
		createUser("alpha", UserRole.OPERATOR, PASSWORD, false);
		createUser("beta", UserRole.OPERATOR, PASSWORD, false);

		get("/api/admin/users?q=ALPH", adminToken).expectStatus().isOk()
				.expectBody().jsonPath("$.totalElements").isEqualTo(1);
		get("/api/admin/users?role=OPERATOR&active=true&page=1&size=1", adminToken).expectStatus().isOk()
				.expectBody()
				.jsonPath("$.totalElements").isEqualTo(2)
				.jsonPath("$.content[0].username").isEqualTo("beta");
		get("/api/admin/users?active=false", adminToken).expectStatus().isOk()
				.expectBody().jsonPath("$.totalElements").isEqualTo(0);
	}

	@Test
	void securityEventFilters() {
		create(request("petrov", "petrov@helpdesk.local", UserRole.REQUESTER, List.of())).expectStatus().isCreated();

		get("/api/admin/security-events?type=USER_CREATED&q=bos&from=2000-01-01&to=2999-01-01", adminToken)
				.expectStatus().isOk()
				.expectBody().jsonPath("$.totalElements").isEqualTo(1);
		get("/api/admin/security-events?type=LOGIN_FAILURE", adminToken).expectStatus().isOk()
				.expectBody().jsonPath("$.totalElements").isEqualTo(0);
		get("/api/admin/security-events?to=2000-01-01", adminToken).expectStatus().isOk()
				.expectBody().jsonPath("$.totalElements").isEqualTo(0);
	}

	private static UserCreateRequest request(String username, String email, UserRole role, List<Long> groupIds) {
		return new UserCreateRequest(username, username, email, role, null, groupIds);
	}

	private RestTestClient.ResponseSpec create(UserCreateRequest request) {
		return client.post().uri("/api/admin/users")
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.exchange();
	}

	private RestTestClient.ResponseSpec update(Long id, UserUpdateRequest request) {
		return client.put().uri("/api/admin/users/{id}", id)
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.exchange();
	}

	private RestTestClient.ResponseSpec get(String uri, String token) {
		return client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}
}
