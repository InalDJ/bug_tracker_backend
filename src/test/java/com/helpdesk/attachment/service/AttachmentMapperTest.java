package com.helpdesk.attachment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.attachment.entity.Attachment;
import com.helpdesk.attachment.repository.AttachmentRepository;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.service.TicketActor;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AttachmentMapperTest {

	private final AttachmentRepository attachmentRepository = mock(AttachmentRepository.class);
	private final UserRepository userRepository = mock(UserRepository.class);
	private final AttachmentMapper mapper = new AttachmentMapper(attachmentRepository, userRepository);

	@BeforeEach
	void setUp() {
		User uploader = mock(User.class);
		when(uploader.getId()).thenReturn(5L);
		when(uploader.getFullName()).thenReturn("Иванов");
		when(uploader.getRole()).thenReturn(UserRole.REQUESTER);
		when(userRepository.findAllById(any())).thenReturn(List.of(uploader));
	}

	@Test
	void canDeleteForOwnerAndAdminOnly() {
		Ticket ticket = ticket(TicketStatus.IN_PROGRESS);
		List<Attachment> items = List.of(attachment(1L, 100L));

		assertThat(mapper.toDtos(items, ticket, actor(5L, UserRole.REQUESTER)).get(0).canDelete()).isTrue();
		assertThat(mapper.toDtos(items, ticket, actor(6L, UserRole.OPERATOR)).get(0).canDelete()).isFalse();
		assertThat(mapper.toDtos(items, ticket, actor(7L, UserRole.ADMIN)).get(0).canDelete()).isTrue();
	}

	@Test
	void cannotDeleteOnTerminalTicket() {
		List<AttachmentDto> dtos = mapper.toDtos(List.of(attachment(1L, 100L)), ticket(TicketStatus.CLOSED),
				actor(5L, UserRole.ADMIN));

		assertThat(dtos.get(0).canDelete()).isFalse();
	}

	@Test
	void forCommentsWithoutIdsSkipsRepository() {
		assertThat(mapper.forComments(ticket(TicketStatus.IN_PROGRESS), actor(5L, UserRole.REQUESTER), List.of()))
				.isEmpty();
		verifyNoInteractions(attachmentRepository);
	}

	@Test
	void forCommentsGroupsByCommentKeepingOrder() {
		Ticket ticket = ticket(TicketStatus.IN_PROGRESS);
		when(attachmentRepository.findByTicketIdOrderByCreatedAtAscIdAsc(ticket.getId()))
				.thenReturn(List.of(attachment(1L, 100L), attachment(2L, 200L), attachment(3L, 100L),
						attachment(4L, 300L), attachment(5L, null)));

		Map<Long, List<AttachmentDto>> result = mapper.forComments(ticket, actor(5L, UserRole.REQUESTER),
				List.of(100L, 200L));

		assertThat(result).containsOnlyKeys(100L, 200L);
		assertThat(result.get(100L)).extracting(AttachmentDto::id).containsExactly(1L, 3L);
		assertThat(result.get(200L)).extracting(AttachmentDto::id).containsExactly(2L);
	}

	private static TicketActor actor(Long id, UserRole role) {
		return new TicketActor(id, role, Set.of());
	}

	private static Ticket ticket(TicketStatus status) {
		Ticket ticket = new Ticket();
		ticket.setStatus(status);
		return ticket;
	}

	private static Attachment attachment(Long id, Long commentId) {
		Attachment attachment = new Attachment();
		attachment.setId(id);
		attachment.setCommentId(commentId);
		attachment.setUploaderId(5L);
		attachment.setOriginalName("a.txt");
		return attachment;
	}
}
