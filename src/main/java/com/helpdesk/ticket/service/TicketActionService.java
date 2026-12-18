package com.helpdesk.ticket.service;

import com.helpdesk.admin.dto.PriorityMatrixEntry;
import com.helpdesk.admin.repository.PriorityMatrixRepository;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.catalog.entity.Category;
import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.catalog.repository.CategoryRepository;
import com.helpdesk.catalog.repository.ExecutorGroupRepository;
import com.helpdesk.common.event.TicketAssignedEvent;
import com.helpdesk.common.event.TicketEscalatedEvent;
import com.helpdesk.common.event.TicketStatusChangedEvent;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.common.util.TextRules;
import com.helpdesk.routing.service.RoutingService;
import com.helpdesk.sla.service.SlaCalculator;
import com.helpdesk.sla.service.SlaDeadlines;
import com.helpdesk.ticket.dto.AssignRequest;
import com.helpdesk.ticket.dto.ChangeStatusRequest;
import com.helpdesk.ticket.dto.ClassificationRequest;
import com.helpdesk.ticket.dto.EscalateRequest;
import com.helpdesk.ticket.dto.RatingRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketComment;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.repository.TicketCommentRepository;
import com.helpdesk.ticket.repository.TicketRepository;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Действия над заявкой: статус, назначение, классификация, эскалация, оценка. */
@Service
@Transactional
public class TicketActionService {

	private static final int MAX_TEXT = 4000;
	private static final int MAX_RATING_COMMENT = 1000;

	private final TicketSupport support;
	private final TicketMapper mapper;
	private final TicketRepository ticketRepository;
	private final TicketCommentRepository commentRepository;
	private final UserRepository userRepository;
	private final CategoryRepository categoryRepository;
	private final ExecutorGroupRepository groupRepository;
	private final PriorityMatrixRepository priorityMatrixRepository;
	private final SlaCalculator slaCalculator;
	private final RoutingService routingService;
	private final Clock clock;
	private final ApplicationEventPublisher publisher;

	public TicketActionService(TicketSupport support, TicketMapper mapper, TicketRepository ticketRepository,
			TicketCommentRepository commentRepository, UserRepository userRepository,
			CategoryRepository categoryRepository, ExecutorGroupRepository groupRepository,
			PriorityMatrixRepository priorityMatrixRepository, SlaCalculator slaCalculator,
			RoutingService routingService, Clock clock, ApplicationEventPublisher publisher) {
		this.support = support;
		this.mapper = mapper;
		this.ticketRepository = ticketRepository;
		this.commentRepository = commentRepository;
		this.userRepository = userRepository;
		this.categoryRepository = categoryRepository;
		this.groupRepository = groupRepository;
		this.priorityMatrixRepository = priorityMatrixRepository;
		this.slaCalculator = slaCalculator;
		this.routingService = routingService;
		this.clock = clock;
		this.publisher = publisher;
	}

	public TicketDto changeStatus(AuthUser user, Long id, ChangeStatusRequest request) {
		TicketStatus target = request.status();
		if (target == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Некорректный запрос.");
		}
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(id, actor);
		support.checkVersion(ticket, request.version());
		TicketStatus from = ticket.getStatus();
		if (!TicketStatusMachine.isValid(from, target)) {
			throw unprocessable("INVALID_STATUS_TRANSITION", "Недопустимый переход статуса.");
		}
		if (!TicketStatusMachine.allowedTransitions(actor, ticket).contains(target)) {
			throw forbidden();
		}
		checkLength("comment", request.comment(), MAX_TEXT);
		checkLength("resolution", request.resolution(), MAX_TEXT);
		String comment = blankToNull(request.comment());
		String resolution = blankToNull(request.resolution());
		if (target == TicketStatus.RESOLVED && resolution == null) {
			throw unprocessable("RESOLUTION_REQUIRED", "Укажите решение.");
		}
		boolean reopen = from == TicketStatus.RESOLVED && target == TicketStatus.IN_PROGRESS;
		boolean commentRequired = target == TicketStatus.AWAITING_REQUESTER
				|| target == TicketStatus.CANCELLED && !TicketAccessPolicy.isOwner(actor, ticket)
				|| reopen;
		if (commentRequired && comment == null) {
			throw unprocessable("COMMENT_REQUIRED", "Укажите комментарий.");
		}

		boolean selfAssign = from == TicketStatus.NEW && target == TicketStatus.IN_PROGRESS
				&& ticket.getAssigneeId() == null
				&& (actor.role() == UserRole.OPERATOR || actor.role() == UserRole.EXECUTOR)
				&& Boolean.TRUE.equals(userRepository.lockAssignable(actor.id()));
		Instant now = clock.instant();
		Long commentId = comment == null ? null : addComment(ticket, actor, comment, false, now).getId();
		support.addHistory(ticket, from, target, actor.id(), commentId, now);
		if (selfAssign) {
			User self = userRepository.findById(actor.id()).orElseThrow();
			ticket.setAssigneeId(actor.id());
			self.setLastAssignedAt(now);
			support.addEvent(ticket, TicketEventType.ASSIGNEE_CHANGED, actor.id(), null, self.getFullName(), now);
		}
		if (target == TicketStatus.RESOLVED) {
			ticket.setResolution(resolution);
			ticket.setResolvedAt(now);
			ticket.setAutoCloseAt(slaCalculator.autoCloseAt(now));
			if (now.isAfter(ticket.getResolutionDueAt()) && ticket.getResolutionBreachedAt() == null) {
				ticket.setResolutionBreachedAt(ticket.getResolutionDueAt());
			}
		}
		if (from == TicketStatus.RESOLVED && target == TicketStatus.CLOSED) {
			ticket.setClosedAt(now);
			ticket.setAutoCloseAt(null);
		}
		if (reopen) {
			ticket.setResolvedAt(null);
			ticket.setAutoCloseAt(null);
		}
		ticket.setStatus(target);
		support.recordFirstResponse(ticket, actor, now);
		TicketDto dto = support.finish(ticket, actor, now);
		publisher.publishEvent(new TicketStatusChangedEvent(ticket.getId(), actor.id(), from, target, comment, now));
		return dto;
	}

	public TicketDto assign(AuthUser user, Long id, AssignRequest request) {
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(id, actor);
		requireOpen(ticket);
		if (!TicketAccessPolicy.permissions(actor, ticket).canAssign()) {
			throw forbidden();
		}
		support.checkVersion(ticket, request.version());
		Long groupId = request.groupId();
		ExecutorGroup group = null;
		if (groupId != null) {
			group = groupRepository.findById(groupId)
					.orElseThrow(() -> invalid("groupId", "Группа не найдена"));
		}
		Long assigneeId = request.assigneeId();
		boolean assigneeChanges = assigneeId != null && !Objects.equals(ticket.getAssigneeId(), assigneeId);
		if (assigneeChanges && !Boolean.TRUE.equals(userRepository.lockAssignable(assigneeId))) {
			throw unprocessable("INVALID_ASSIGNEE", "Этого пользователя нельзя назначить исполнителем.");
		}
		User next = assigneeId == null ? null : userRepository.findById(assigneeId).orElse(null);
		if (assigneeId != null && !canBeAssignee(next)) {
			throw unprocessable("INVALID_ASSIGNEE", "Этого пользователя нельзя назначить исполнителем.");
		}

		Instant now = clock.instant();
		Long prevAssigneeId = ticket.getAssigneeId();
		Long prevGroupId = ticket.getGroupId();
		if (!Objects.equals(ticket.getAssigneeId(), assigneeId)) {
			support.addEvent(ticket, TicketEventType.ASSIGNEE_CHANGED, actor.id(), fullName(ticket.getAssigneeId()),
					next == null ? null : next.getFullName(), now);
			ticket.setAssigneeId(assigneeId);
			if (next != null) {
				next.setLastAssignedAt(now);
			}
		}
		if (!Objects.equals(ticket.getGroupId(), groupId)) {
			support.addEvent(ticket, TicketEventType.GROUP_CHANGED, actor.id(), groupName(ticket.getGroupId()),
					group == null ? null : group.getName(), now);
			ticket.setGroupId(groupId);
		}
		support.recordFirstResponse(ticket, actor, now);
		TicketDto dto = support.finish(ticket, actor, now);
		publishAssignment(ticket, actor, prevAssigneeId, prevGroupId, now);
		return dto;
	}

	public TicketDto classify(AuthUser user, Long id, ClassificationRequest request) {
		boolean hasImpact = request.impact() != null;
		boolean hasUrgency = request.urgency() != null;
		if (request.priority() != null && (hasImpact || hasUrgency)) {
			throw invalid("priority", "Укажите либо приоритет, либо воздействие и срочность");
		}
		if (hasImpact != hasUrgency) {
			throw invalid(hasImpact ? "urgency" : "impact", "Укажите воздействие и срочность");
		}
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(id, actor);
		requireOpen(ticket);
		if (!TicketAccessPolicy.permissions(actor, ticket).canClassify()) {
			throw forbidden();
		}
		support.checkVersion(ticket, request.version());
		Long categoryId = request.categoryId();
		Category category = categoryId == null ? null : categoryRepository.findById(categoryId).orElse(null);
		if (categoryId != null && category == null) {
			throw invalid("categoryId", "Категория не найдена");
		}
		boolean categoryChanged = !Objects.equals(categoryId, ticket.getCategoryId());
		if (categoryChanged && category != null && !selectable(category)) {
			throw unprocessable("CATEGORY_INACTIVE", "Категория неактивна.");
		}

		TicketPriority priority = ticket.getPriority();
		if (hasImpact) {
			priority = priorityMatrixRepository.findAll().stream()
					.filter(e -> e.impact() == request.impact() && e.urgency() == request.urgency())
					.map(PriorityMatrixEntry::priority)
					.findFirst()
					.orElseThrow();
			ticket.setImpact(request.impact());
			ticket.setUrgency(request.urgency());
		} else if (request.priority() != null) {
			priority = request.priority();
			ticket.setImpact(null);
			ticket.setUrgency(null);
		}

		Instant now = clock.instant();
		boolean priorityChanged = priority != ticket.getPriority();
		if (categoryChanged) {
			support.addEvent(ticket, TicketEventType.CATEGORY_CHANGED, actor.id(),
					mapper.categoryPath(ticket.getCategoryId()), mapper.categoryPath(categoryId), now);
			ticket.setCategoryId(categoryId);
		}
		if (priorityChanged) {
			support.addEvent(ticket, TicketEventType.PRIORITY_CHANGED, actor.id(), ticket.getPriority().name(),
					priority.name(), now);
			ticket.setPriority(priority);
		}
		if (categoryChanged || priorityChanged) {
			recalculateSla(ticket, now);
		}
		Long prevAssigneeId = ticket.getAssigneeId();
		Long prevGroupId = ticket.getGroupId();
		if (categoryChanged && ticket.getStatus() == TicketStatus.NEW && ticket.getAssigneeId() == null) {
			routingService.route(ticket, now);
		}
		support.recordFirstResponse(ticket, actor, now);
		TicketDto dto = support.finish(ticket, actor, now);
		// без маршрутизации исполнитель и группа не меняются
		publishAssignment(ticket, actor, prevAssigneeId, prevGroupId, now);
		return dto;
	}

	/** Роль ADMIN проверяется в SecurityConfig. */
	public TicketDto escalate(AuthUser user, Long id, EscalateRequest request) {
		String text = request.comment() == null ? "" : request.comment();
		if (text.trim().isEmpty()) {
			throw invalid("comment", "Введите текст");
		}
		checkLength("comment", text, MAX_TEXT);
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(id, actor);
		requireOpen(ticket);
		support.checkVersion(ticket, request.version());

		Instant now = clock.instant();
		addComment(ticket, actor, text, true, now);
		support.addEvent(ticket, TicketEventType.ESCALATED, actor.id(), null, null, now);
		TicketDto dto = support.finish(ticket, actor, now);
		publisher.publishEvent(new TicketEscalatedEvent(ticket.getId(), actor.id(), text, now));
		return dto;
	}

	public TicketDto rate(AuthUser user, Long id, RatingRequest request) {
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(id, actor);
		support.checkVersion(ticket, request.version());
		if (!TicketAccessPolicy.isOwner(actor, ticket)) {
			throw forbidden();
		}
		if (ticket.getStatus() != TicketStatus.CLOSED) {
			throw unprocessable("TICKET_NOT_CLOSED", "Оценить можно только закрытую заявку.");
		}
		if (ticket.getRating() != null) {
			throw new ApiException(HttpStatus.CONFLICT, "ALREADY_RATED", "Заявка уже оценена.");
		}
		Integer score = request.score();
		if (score == null || score < 1 || score > 5) {
			throw invalid("score", "Оценка от 1 до 5");
		}
		checkLength("comment", request.comment(), MAX_RATING_COMMENT);

		Instant now = clock.instant();
		ticket.setRating(score.shortValue());
		ticket.setRatingComment(blankToNull(request.comment()));
		ticket.setRatedAt(now);
		support.addEvent(ticket, TicketEventType.RATED, actor.id(), null, String.valueOf(score), now);
		return support.finish(ticket, actor, now);
	}

	/** Снимает пользователя с незакрытых заявок (деактивация, раздел 14.10). */
	public void unassignUser(Long userId, String fullName, Long actorId) {
		Instant now = clock.instant();
		List<Ticket> tickets = ticketRepository.findByAssigneeIdAndStatusNotIn(userId,
				EnumSet.of(TicketStatus.CLOSED, TicketStatus.CANCELLED));
		for (Ticket ticket : tickets) {
			ticket.setAssigneeId(null);
			ticket.setUpdatedAt(now);
			support.addEvent(ticket, TicketEventType.ASSIGNEE_CHANGED, actorId, fullName, null, now);
		}
	}

	/** Новые сроки от времени создания; отметки по еще не наступившим срокам сбрасываются. */
	private void recalculateSla(Ticket ticket, Instant now) {
		SlaDeadlines deadlines = slaCalculator.calculate(ticket.getCreatedAt(), ticket.getCategoryId(),
				ticket.getPriority());
		ticket.setResponseDueAt(deadlines.responseDueAt());
		ticket.setResponseWarningAt(deadlines.responseWarningAt());
		ticket.setResolutionDueAt(deadlines.resolutionDueAt());
		ticket.setResolutionWarningAt(deadlines.resolutionWarningAt());
		if (ticket.getFirstResponseAt() == null) {
			if (deadlines.responseDueAt().isAfter(now)) {
				ticket.setResponseBreachedAt(null);
			}
			if (deadlines.responseWarningAt().isAfter(now)) {
				ticket.setResponseWarnedAt(null);
			}
		}
		if (ticket.getResolvedAt() == null) {
			if (deadlines.resolutionDueAt().isAfter(now)) {
				ticket.setResolutionBreachedAt(null);
			}
			if (deadlines.resolutionWarningAt().isAfter(now)) {
				ticket.setResolutionWarnedAt(null);
			}
		}
	}

	private void publishAssignment(Ticket ticket, TicketActor actor, Long prevAssigneeId, Long prevGroupId,
			Instant now) {
		if (!Objects.equals(ticket.getAssigneeId(), prevAssigneeId) || !Objects.equals(ticket.getGroupId(), prevGroupId)) {
			publisher.publishEvent(new TicketAssignedEvent(ticket.getId(), actor.id(), prevAssigneeId, prevGroupId, now));
		}
	}

	private TicketComment addComment(Ticket ticket, TicketActor actor, String body, boolean internal, Instant now) {
		TicketComment comment = new TicketComment();
		comment.setTicketId(ticket.getId());
		comment.setAuthorId(actor.id());
		comment.setBody(body);
		comment.setInternal(internal);
		comment.setCreatedAt(now);
		return commentRepository.save(comment);
	}

	/** Категорию можно выбрать, только если активны она и ее родитель. */
	private boolean selectable(Category c) {
		return c.isActive() && (c.getParentId() == null
				|| categoryRepository.findById(c.getParentId()).map(Category::isActive).orElse(false));
	}

	private String fullName(Long userId) {
		return userId == null ? null : userRepository.findById(userId).map(User::getFullName).orElse(null);
	}

	private String groupName(Long groupId) {
		return groupId == null ? null : groupRepository.findById(groupId).map(ExecutorGroup::getName).orElse(null);
	}

	private static boolean canBeAssignee(User user) {
		return user != null && user.isActive()
				&& (user.getRole() == UserRole.EXECUTOR || user.getRole() == UserRole.OPERATOR);
	}

	private static void requireOpen(Ticket ticket) {
		if (TicketAccessPolicy.isTerminal(ticket.getStatus())) {
			throw unprocessable("TICKET_CLOSED", "Заявка закрыта.");
		}
	}

	private static void checkLength(String field, String value, int max) {
		if (value != null && value.length() > max) {
			throw invalid(field, "Не более " + max + " символов");
		}
		if (value != null && !TextRules.isMultiLine(value)) {
			throw invalid(field, "Недопустимые символы");
		}
	}

	private static String blankToNull(String value) {
		return value == null || value.trim().isEmpty() ? null : value;
	}

	private static ApiException invalid(String field, String message) {
		return Problems.validation(List.of(new ApiFieldError(field, message)));
	}

	private static ApiException unprocessable(String code, String detail) {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, code, detail);
	}

	private static ApiException forbidden() {
		return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав.");
	}
}
