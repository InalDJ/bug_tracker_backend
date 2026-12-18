package com.helpdesk.ticket;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.common.web.PageResponse;
import com.helpdesk.ticket.dto.AssignRequest;
import com.helpdesk.ticket.dto.ChangeStatusRequest;
import com.helpdesk.ticket.dto.CommentCreateRequest;
import com.helpdesk.ticket.dto.CommentDto;
import com.helpdesk.ticket.dto.StatusHistoryDto;
import com.helpdesk.ticket.dto.TicketCreateRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.dto.TicketEventDto;
import com.helpdesk.ticket.dto.TicketSummaryDto;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

public abstract class TicketTestBase extends IntegrationTestBase {

	protected static final String PASSWORD = "Secret2026";
	/** Первая корневая категория из V11. */
	protected static final long CATEGORY_ID = 1L;

	protected User requester;
	protected User operator;
	protected User executor;
	protected User admin;

	@BeforeEach
	void createActors() {
		requester = user("requester", UserRole.REQUESTER);
		operator = user("operator", UserRole.OPERATOR);
		executor = user("executor", UserRole.EXECUTOR);
		admin = user("boss", UserRole.ADMIN);
	}

	protected User user(String username, UserRole role) {
		return createUser(username, role, PASSWORD, false);
	}

	protected Long group(String name) {
		return jdbc.queryForObject("INSERT INTO executor_group(name) VALUES (?) RETURNING id", Long.class, name);
	}

	protected void addToGroup(User user, Long groupId) {
		jdbc.update("INSERT INTO user_group(user_id, group_id) VALUES (?, ?)", user.getId(), groupId);
	}

	protected void linkCategory(Long categoryId, Long groupId) {
		jdbc.update("INSERT INTO category_group(category_id, group_id) VALUES (?, ?)", categoryId, groupId);
	}

	/** Строки порога в seed нет. */
	protected void setMaxAssignments(int max) {
		jdbc.update("INSERT INTO app_setting(key, value) VALUES ('routing.max_assignments_per_executor', ?)",
				String.valueOf(max));
	}

	protected TicketDto createTicket(User author) {
		return createTicket(author, "Не открывается AutoCAD", "Ошибка при запуске", CATEGORY_ID, null);
	}

	protected TicketDto createTicket(User author, String title, String description, Long categoryId,
			TicketPriority priority) {
		return post(author, "/api/tickets", new TicketCreateRequest(title, description, categoryId, priority))
				.expectStatus().isCreated()
				.expectBody(TicketDto.class).returnResult().getResponseBody();
	}

	protected RestTestClient.ResponseSpec changeStatus(User actor, Long id, TicketStatus status, String comment,
			String resolution) {
		return patch(actor, "/api/tickets/" + id + "/status",
				new ChangeStatusRequest(status, comment, resolution, null));
	}

	protected TicketDto moved(User actor, Long id, TicketStatus status, String comment, String resolution) {
		return ticket(changeStatus(actor, id, status, comment, resolution));
	}

	protected RestTestClient.ResponseSpec assign(User actor, Long id, Long assigneeId, Long groupId) {
		return patch(actor, "/api/tickets/" + id + "/assignee", new AssignRequest(assigneeId, groupId, null));
	}

	protected RestTestClient.ResponseSpec addComment(User actor, Long id, String body, boolean internal) {
		return post(actor, "/api/tickets/" + id + "/comments", new CommentCreateRequest(body, internal));
	}

	protected TicketDto load(User actor, Long id) {
		return ticket(get(actor, "/api/tickets/" + id));
	}

	protected static TicketDto ticket(RestTestClient.ResponseSpec response) {
		return response.expectStatus().isOk().expectBody(TicketDto.class).returnResult().getResponseBody();
	}

	protected List<CommentDto> comments(User actor, Long id) {
		return Arrays.asList(get(actor, "/api/tickets/" + id + "/comments").expectStatus().isOk()
				.expectBody(CommentDto[].class).returnResult().getResponseBody());
	}

	protected List<StatusHistoryDto> history(User actor, Long id) {
		return Arrays.asList(get(actor, "/api/tickets/" + id + "/history").expectStatus().isOk()
				.expectBody(StatusHistoryDto[].class).returnResult().getResponseBody());
	}

	protected List<TicketEventDto> events(User actor, Long id) {
		return Arrays.asList(get(actor, "/api/tickets/" + id + "/events").expectStatus().isOk()
				.expectBody(TicketEventDto[].class).returnResult().getResponseBody());
	}

	/** Идентификаторы заявок списка в порядке ответа. */
	protected List<Long> listIds(User actor, String uri, Object... variables) {
		return client.get().uri(uri, variables)
				.header(HttpHeaders.AUTHORIZATION, bearer(actor))
				.exchange().expectStatus().isOk()
				.expectBody(new ParameterizedTypeReference<PageResponse<TicketSummaryDto>>() {
				}).returnResult().getResponseBody()
				.content().stream().map(TicketSummaryDto::id).toList();
	}

	protected RestTestClient.ResponseSpec get(User actor, String uri) {
		return client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(actor)).exchange();
	}

	protected RestTestClient.ResponseSpec post(User actor, String uri, Object body) {
		return client.post().uri(uri)
				.header(HttpHeaders.AUTHORIZATION, bearer(actor))
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.exchange();
	}

	protected RestTestClient.ResponseSpec patch(User actor, String uri, Object body) {
		return client.patch().uri(uri)
				.header(HttpHeaders.AUTHORIZATION, bearer(actor))
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.exchange();
	}
}
