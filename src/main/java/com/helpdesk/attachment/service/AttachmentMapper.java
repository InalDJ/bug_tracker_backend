package com.helpdesk.attachment.service;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.attachment.entity.Attachment;
import com.helpdesk.attachment.repository.AttachmentRepository;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.service.CommentAttachments;
import com.helpdesk.ticket.service.TicketAccessPolicy;
import com.helpdesk.ticket.service.TicketActor;
import com.helpdesk.user.dto.UserShortDto;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.repository.UserRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class AttachmentMapper implements CommentAttachments {

	private final AttachmentRepository attachmentRepository;
	private final UserRepository userRepository;

	public AttachmentMapper(AttachmentRepository attachmentRepository, UserRepository userRepository) {
		this.attachmentRepository = attachmentRepository;
		this.userRepository = userRepository;
	}

	public List<AttachmentDto> toDtos(List<Attachment> items, Ticket ticket, TicketActor actor) {
		Map<Long, UserShortDto> users = users(items.stream().map(Attachment::getUploaderId).collect(Collectors.toSet()));
		return items.stream()
				.map(a -> new AttachmentDto(a.getId(), a.getTicketId(), a.getCommentId(), a.getOriginalName(),
						a.getContentType(), a.getSizeBytes(), a.isInternal(), users.get(a.getUploaderId()),
						a.getCreatedAt(), TicketAccessPolicy.canDeleteAttachment(actor, ticket, a.getUploaderId())))
				.toList();
	}

	@Override
	public Map<Long, List<AttachmentDto>> forComments(Ticket ticket, TicketActor actor, Collection<Long> commentIds) {
		if (commentIds.isEmpty()) {
			return Map.of();
		}
		Set<Long> wanted = new HashSet<>(commentIds);
		List<Attachment> items = attachmentRepository.findByTicketIdOrderByCreatedAtAscIdAsc(ticket.getId()).stream()
				.filter(a -> wanted.contains(a.getCommentId()))
				.toList();
		return toDtos(items, ticket, actor).stream().collect(Collectors.groupingBy(AttachmentDto::commentId));
	}

	private Map<Long, UserShortDto> users(Set<Long> ids) {
		Map<Long, UserShortDto> users = userRepository.findAllById(ids).stream()
				.map(user -> new UserShortDto(user.getId(), user.getFullName(), user.getRole()))
				.collect(Collectors.toMap(UserShortDto::id, Function.identity()));
		for (Long id : ids) {
			if (!users.containsKey(id)) {
				throw new IllegalStateException("Нет пользователя " + id);
			}
		}
		return users;
	}
}
