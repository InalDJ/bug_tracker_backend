package com.helpdesk.ticket.controller;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.web.PageResponse;
import com.helpdesk.common.web.Paging;
import com.helpdesk.common.web.RequestParams;
import com.helpdesk.ticket.dto.AssignRequest;
import com.helpdesk.ticket.dto.ChangeStatusRequest;
import com.helpdesk.ticket.dto.ClassificationRequest;
import com.helpdesk.ticket.dto.CommentCreateRequest;
import com.helpdesk.ticket.dto.CommentDto;
import com.helpdesk.ticket.dto.EscalateRequest;
import com.helpdesk.ticket.dto.RatingRequest;
import com.helpdesk.ticket.dto.SlaState;
import com.helpdesk.ticket.dto.StatusHistoryDto;
import com.helpdesk.ticket.dto.TicketCountersDto;
import com.helpdesk.ticket.dto.TicketCreateRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.dto.TicketEventDto;
import com.helpdesk.ticket.dto.TicketSummaryDto;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.service.CommentService;
import com.helpdesk.ticket.service.TicketActionService;
import com.helpdesk.ticket.service.TicketFilter;
import com.helpdesk.ticket.service.TicketService;
import com.helpdesk.ticket.service.TicketSort;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tickets")
@SecurityRequirement(name = "bearerAuth")
public class TicketController {

	private final TicketService ticketService;
	private final TicketActionService actionService;
	private final CommentService commentService;

	public TicketController(TicketService ticketService, TicketActionService actionService,
			CommentService commentService) {
		this.ticketService = ticketService;
		this.actionService = actionService;
		this.commentService = commentService;
	}

	@GetMapping
	public PageResponse<TicketSummaryDto> list(@AuthenticationPrincipal AuthUser user,
			@RequestParam(name = "status", required = false) List<TicketStatus> status,
			@RequestParam(name = "priority", required = false) List<TicketPriority> priority,
			@RequestParam(name = "categoryId", required = false) Long categoryId,
			@RequestParam(name = "assigneeId", required = false) Long assigneeId,
			@RequestParam(name = "unassigned", required = false) String unassigned,
			@RequestParam(name = "groupId", required = false) Long groupId,
			@RequestParam(name = "createdFrom", required = false) String createdFrom,
			@RequestParam(name = "createdTo", required = false) String createdTo,
			@RequestParam(name = "q", required = false) String q,
			@RequestParam(name = "mine", required = false) String mine,
			@RequestParam(name = "sla", required = false) String sla,
			@RequestParam(name = "page", required = false) String page,
			@RequestParam(name = "size", required = false) String size,
			@RequestParam(name = "sortBy", required = false) String sortBy,
			@RequestParam(name = "sortDir", required = false) String sortDir) {
		TicketFilter filter = new TicketFilter(status, priority, categoryId, assigneeId,
				Boolean.TRUE.equals(RequestParams.strictBoolean("unassigned", unassigned)), groupId,
				RequestParams.isoDate("createdFrom", createdFrom), RequestParams.isoDate("createdTo", createdTo), q,
				Boolean.TRUE.equals(RequestParams.strictBoolean("mine", mine)), slaFilter(sla));
		return PageResponse.of(ticketService.list(user, filter,
				Paging.of(page, size, TicketSort.resolve(sortBy, sortDir, user.role()))));
	}

	@GetMapping("/counters")
	public TicketCountersDto counters(@AuthenticationPrincipal AuthUser user) {
		return ticketService.counters(user);
	}

	@PostMapping
	public ResponseEntity<TicketDto> create(@AuthenticationPrincipal AuthUser user,
			@RequestBody TicketCreateRequest request) {
		TicketDto created = ticketService.create(user, request);
		return ResponseEntity.created(URI.create("/api/tickets/" + created.id())).body(created);
	}

	@GetMapping("/{id:\\d+}")
	public TicketDto get(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id) {
		return ticketService.get(user, id);
	}

	@PatchMapping("/{id:\\d+}/status")
	public TicketDto changeStatus(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id,
			@RequestBody ChangeStatusRequest request) {
		return actionService.changeStatus(user, id, request);
	}

	@PatchMapping("/{id:\\d+}/assignee")
	public TicketDto assign(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id,
			@RequestBody AssignRequest request) {
		return actionService.assign(user, id, request);
	}

	@PatchMapping("/{id:\\d+}/classification")
	public TicketDto classify(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id,
			@RequestBody ClassificationRequest request) {
		return actionService.classify(user, id, request);
	}

	@PostMapping("/{id:\\d+}/escalate")
	public TicketDto escalate(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id,
			@RequestBody EscalateRequest request) {
		return actionService.escalate(user, id, request);
	}

	@PostMapping("/{id:\\d+}/rating")
	public TicketDto rate(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id,
			@RequestBody RatingRequest request) {
		return actionService.rate(user, id, request);
	}

	@GetMapping("/{id:\\d+}/comments")
	public List<CommentDto> comments(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id) {
		return commentService.list(user, id);
	}

	@PostMapping("/{id:\\d+}/comments")
	@ResponseStatus(HttpStatus.CREATED)
	public CommentDto addComment(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id,
			@RequestBody CommentCreateRequest request) {
		return commentService.add(user, id, request);
	}

	@GetMapping("/{id:\\d+}/history")
	public List<StatusHistoryDto> history(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id) {
		return commentService.history(user, id);
	}

	@GetMapping("/{id:\\d+}/events")
	public List<TicketEventDto> events(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id) {
		return commentService.events(user, id);
	}

	private static SlaState slaFilter(String value) {
		if (value == null) {
			return null;
		}
		return switch (value) {
			case "OK" -> SlaState.OK;
			case "WARNING" -> SlaState.WARNING;
			case "BREACHED" -> SlaState.BREACHED;
			default -> throw new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
					"Неверное значение параметра sla.");
		};
	}
}
