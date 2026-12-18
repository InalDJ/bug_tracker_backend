package com.helpdesk.attachment.dto;

import com.helpdesk.user.dto.UserShortDto;
import java.time.Instant;

public record AttachmentDto(
		Long id,
		Long ticketId,
		Long commentId,
		String fileName,
		String contentType,
		long sizeBytes,
		boolean internal,
		UserShortDto uploadedBy,
		Instant createdAt,
		boolean canDelete) {
}
