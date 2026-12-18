package com.helpdesk.ticket.service;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.catalog.entity.Category;
import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.catalog.repository.CategoryRepository;
import com.helpdesk.catalog.repository.ExecutorGroupRepository;
import com.helpdesk.ticket.dto.CategoryRefDto;
import com.helpdesk.ticket.dto.CommentDto;
import com.helpdesk.ticket.dto.RatingDto;
import com.helpdesk.ticket.dto.StatusHistoryDto;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.dto.TicketEventDto;
import com.helpdesk.ticket.dto.TicketSummaryDto;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketComment;
import com.helpdesk.ticket.entity.TicketEvent;
import com.helpdesk.ticket.entity.TicketStatusHistory;
import com.helpdesk.ticket.repository.TicketCommentRepository;
import com.helpdesk.user.dto.GroupRefDto;
import com.helpdesk.user.dto.UserShortDto;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

@Component
public class TicketMapper {

	private final UserRepository userRepository;
	private final CategoryRepository categoryRepository;
	private final ExecutorGroupRepository groupRepository;
	private final TicketCommentRepository commentRepository;
	private final CommentAttachments commentAttachments;

	public TicketMapper(UserRepository userRepository, CategoryRepository categoryRepository,
			ExecutorGroupRepository groupRepository, TicketCommentRepository commentRepository,
			CommentAttachments commentAttachments) {
		this.userRepository = userRepository;
		this.categoryRepository = categoryRepository;
		this.groupRepository = groupRepository;
		this.commentRepository = commentRepository;
		this.commentAttachments = commentAttachments;
	}

	public List<TicketSummaryDto> toSummaries(List<Ticket> tickets, Instant now) {
		Map<Long, UserShortDto> users = users(tickets.stream()
				.flatMap(t -> Stream.of(t.getRequesterId(), t.getAssigneeId())));
		Map<Long, Category> categories = categories();
		Map<Long, ExecutorGroup> groups = groups();
		return tickets.stream().map(t -> summary(t, users, categories, groups, now)).toList();
	}

	public TicketDto toDto(Ticket t, TicketActor actor, Instant now) {
		TicketSummaryDto summary = toSummaries(List.of(t), now).get(0);
		RatingDto rating = t.getRating() == null ? null
				: new RatingDto(t.getRating(), t.getRatingComment(), t.getRatedAt());
		return new TicketDto(summary.id(), summary.number(), summary.title(), t.getDescription(), summary.status(),
				summary.priority(), t.getImpact(), t.getUrgency(), summary.category(), summary.requester(),
				summary.assignee(), summary.group(), t.getResolution(), summary.createdAt(), summary.updatedAt(),
				t.getResolvedAt(), t.getClosedAt(), t.getAutoCloseAt(), TicketSla.info(t, now), rating,
				TicketStatusMachine.allowedTransitions(actor, t), TicketAccessPolicy.permissions(actor, t),
				t.getVersion());
	}

	public List<CommentDto> toComments(List<TicketComment> comments, Ticket ticket, TicketActor actor) {
		Map<Long, UserShortDto> users = users(comments.stream().map(TicketComment::getAuthorId));
		Map<Long, List<AttachmentDto>> attachments = commentAttachments.forComments(ticket, actor,
				comments.stream().map(TicketComment::getId).toList());
		return comments.stream()
				.map(c -> new CommentDto(c.getId(), c.getTicketId(), users.get(c.getAuthorId()), c.getBody(),
						c.isInternal(), c.getCreatedAt(), attachments.getOrDefault(c.getId(), List.of())))
				.toList();
	}

	public List<StatusHistoryDto> toHistory(List<TicketStatusHistory> history, TicketActor actor) {
		Map<Long, UserShortDto> users = users(history.stream().map(TicketStatusHistory::getChangedBy));
		Set<Long> commentIds = history.stream()
				.map(TicketStatusHistory::getCommentId)
				.filter(Objects::nonNull)
				.collect(Collectors.toSet());
		Map<Long, TicketComment> comments = commentRepository.findAllById(commentIds).stream()
				.collect(Collectors.toMap(TicketComment::getId, Function.identity()));
		return history.stream().map(h -> {
			TicketComment comment = comments.get(h.getCommentId());
			boolean hidden = comment != null && !TicketAccessPolicy.commentVisible(actor.role(), comment.isInternal());
			return new StatusHistoryDto(h.getId(), h.getFromStatus(), h.getToStatus(), users.get(h.getChangedBy()),
					h.getChangedAt(), hidden || comment == null ? null : comment.getBody(),
					hidden ? null : h.getCommentId());
		}).toList();
	}

	public List<TicketEventDto> toEvents(List<TicketEvent> events) {
		Map<Long, UserShortDto> users = users(events.stream().map(TicketEvent::getActorId));
		return events.stream()
				.map(e -> new TicketEventDto(e.getId(), e.getType(), users.get(e.getActorId()), e.getOldValue(),
						e.getNewValue(), e.getCreatedAt()))
				.toList();
	}

	/** «Родитель / Имя», для корневой категории - «Имя». */
	public String categoryPath(Long categoryId) {
		if (categoryId == null) {
			return null;
		}
		Category category = categoryRepository.findById(categoryId).orElse(null);
		if (category == null) {
			return null;
		}
		if (category.getParentId() == null) {
			return category.getName();
		}
		return categoryRepository.findById(category.getParentId())
				.map(parent -> parent.getName() + " / " + category.getName())
				.orElse(category.getName());
	}

	private static TicketSummaryDto summary(Ticket t, Map<Long, UserShortDto> users, Map<Long, Category> categories,
			Map<Long, ExecutorGroup> groups, Instant now) {
		ExecutorGroup group = groups.get(t.getGroupId());
		return new TicketSummaryDto(t.getId(), t.getNumber(), t.getTitle(), t.getStatus(), t.getPriority(),
				categoryRef(categories, t.getCategoryId()), users.get(t.getRequesterId()), users.get(t.getAssigneeId()),
				group == null ? null : new GroupRefDto(group.getId(), group.getName()), t.getCreatedAt(),
				t.getUpdatedAt(), TicketSla.brief(t, now));
	}

	private static CategoryRefDto categoryRef(Map<Long, Category> categories, Long id) {
		Category category = categories.get(id);
		if (category == null) {
			return null;
		}
		Category parent = categories.get(category.getParentId());
		return new CategoryRefDto(category.getId(), category.getName(), category.getParentId(),
				parent == null ? null : parent.getName());
	}

	private Map<Long, UserShortDto> users(Stream<Long> userIds) {
		Set<Long> ids = userIds.filter(Objects::nonNull).collect(Collectors.toSet());
		Map<Long, UserShortDto> users = userRepository.findAllById(ids).stream()
				.collect(Collectors.toMap(User::getId,
						user -> new UserShortDto(user.getId(), user.getFullName(), user.getRole())));
		for (Long id : ids) {
			if (!users.containsKey(id)) {
				throw new IllegalStateException("Нет пользователя " + id);
			}
		}
		return users;
	}

	private Map<Long, Category> categories() {
		return categoryRepository.findAll().stream()
				.collect(Collectors.toMap(Category::getId, Function.identity()));
	}

	private Map<Long, ExecutorGroup> groups() {
		return groupRepository.findAll().stream()
				.collect(Collectors.toMap(ExecutorGroup::getId, Function.identity()));
	}
}
