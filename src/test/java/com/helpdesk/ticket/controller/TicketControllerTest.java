package com.helpdesk.ticket.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.ticket.dto.ChangeStatusRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.service.CommentService;
import com.helpdesk.ticket.service.TicketActionService;
import com.helpdesk.ticket.service.TicketService;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = TicketController.class)
@Import(WebSliceTestConfig.class)
class TicketControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private TicketService ticketService;

	@MockitoBean
	private TicketActionService actionService;

	@MockitoBean
	private CommentService commentService;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	@Test
	void unknownSortFieldIsRejected() throws Exception {
		mvc.perform(authorized(get("/api/tickets?sortBy=nonExistentField"), UserRole.OPERATOR))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_SORT_FIELD"))
				.andExpect(jsonPath("$.detail").value("Сортировка по полю nonExistentField не поддерживается."));
	}

	@ParameterizedTest
	@CsvSource({
			"sortDir=up",
			"status=FOO",
			"sla=MET",
			"createdFrom=2026-13-45",
			"mine=yes"})
	void malformedListParameters(String query) throws Exception {
		String name = query.substring(0, query.indexOf('='));
		mvc.perform(authorized(get("/api/tickets?" + query), UserRole.OPERATOR))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
				.andExpect(jsonPath("$.detail").value("Неверное значение параметра " + name + "."));
	}

	@Test
	void zeroSizeIsInvalid() throws Exception {
		mvc.perform(authorized(get("/api/tickets?size=0"), UserRole.OPERATOR))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[0].field").value("size"));
	}

	@Test
	void staffDefaultSort() throws Exception {
		assertDefaultSort(UserRole.OPERATOR,
				Sort.by(Sort.Order.desc("priority"), Sort.Order.asc("createdAt"), Sort.Order.asc("id")));
	}

	@Test
	void requesterDefaultSort() throws Exception {
		assertDefaultSort(UserRole.REQUESTER, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
	}

	@Test
	void createReturnsLocation() throws Exception {
		TicketDto ticket = new TicketDto(15L, "20260609-0001", "Тема", "Описание", TicketStatus.NEW,
				TicketPriority.MEDIUM, null, null, null, null, null, null, null, Instant.EPOCH, Instant.EPOCH, null,
				null, null, null, null, List.of(), null, 0);
		when(ticketService.create(any(), any())).thenReturn(ticket);

		mvc.perform(authorized(post("/api/tickets"), UserRole.REQUESTER)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"title\":\"Тема\",\"description\":\"Описание\"}"))
				.andExpect(status().isCreated())
				.andExpect(header().string(HttpHeaders.LOCATION, "/api/tickets/15"))
				.andExpect(jsonPath("$.number").value("20260609-0001"));
	}

	@Test
	void statusChangePassesBody() throws Exception {
		mvc.perform(authorized(patch("/api/tickets/5/status"), UserRole.OPERATOR)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"IN_PROGRESS\",\"comment\":\"Принято\",\"version\":3}"))
				.andExpect(status().isOk());

		verify(actionService).changeStatus(any(), eq(5L),
				eq(new ChangeStatusRequest(TicketStatus.IN_PROGRESS, "Принято", null, 3L)));
	}

	@Test
	void operatorCannotEscalate() throws Exception {
		mvc.perform(authorized(post("/api/tickets/5/escalate"), UserRole.OPERATOR)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"comment\":\"Срочно\"}"))
				.andExpect(status().isForbidden());

		verifyNoInteractions(actionService);
	}

	@Test
	void nonNumericIdIsNotFound() throws Exception {
		mvc.perform(authorized(get("/api/tickets/abc"), UserRole.OPERATOR))
				.andExpect(status().isNotFound());
	}

	private void assertDefaultSort(UserRole role, Sort sort) throws Exception {
		PageRequest expected = PageRequest.of(0, 20, sort);
		when(ticketService.list(any(), any(), any())).thenReturn(new PageImpl<>(List.of(), expected, 0));

		mvc.perform(authorized(get("/api/tickets"), role)).andExpect(status().isOk());

		verify(ticketService).list(any(), any(), eq(expected));
	}

	private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder, UserRole role) {
		var user = TestUsers.register(userRepository, role.ordinal() + 1, role, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
