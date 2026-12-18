package com.helpdesk.attachment.controller;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.attachment.service.AttachmentContent;
import com.helpdesk.attachment.service.AttachmentService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearerAuth")
public class AttachmentController {

	private final AttachmentService service;

	public AttachmentController(AttachmentService service) {
		this.service = service;
	}

	@PostMapping("/tickets/{id:\\d+}/attachments")
	@ResponseStatus(HttpStatus.CREATED)
	public List<AttachmentDto> upload(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id,
			@RequestParam(name = "files", required = false) List<MultipartFile> files,
			@RequestParam(name = "commentId", required = false) String commentId, HttpServletRequest request) {
		// без consumes: иначе 415, который пересекается с ATTACHMENT_TYPE_NOT_ALLOWED
		String contentType = request.getContentType();
		if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("multipart/form-data")) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Некорректный запрос.");
		}
		return service.upload(user, id, files, commentId);
	}

	@GetMapping("/tickets/{id:\\d+}/attachments")
	public List<AttachmentDto> list(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id) {
		return service.list(user, id);
	}

	@GetMapping("/attachments/{id:\\d+}/content")
	public ResponseEntity<Resource> content(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id,
			@RequestParam(name = "inline", required = false) String inline) {
		AttachmentContent content = service.content(user, id, "true".equals(inline));
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(content.contentType()))
				.header(HttpHeaders.CONTENT_DISPOSITION, content.contentDisposition())
				.header("X-Content-Type-Options", "nosniff")
				.body(new FileSystemResource(content.path()));
	}

	@DeleteMapping("/attachments/{id:\\d+}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id) {
		service.delete(user, id);
	}
}
