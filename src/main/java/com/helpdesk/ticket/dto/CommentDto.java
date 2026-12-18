package com.helpdesk.ticket.dto;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.user.dto.UserShortDto;
import java.time.Instant;
import java.util.List;

public record CommentDto(
		Long id,
		Long ticketId,
		UserShortDto author,
		String body,
		boolean internal,
		Instant createdAt,
		List<AttachmentDto> attachments) {
}
