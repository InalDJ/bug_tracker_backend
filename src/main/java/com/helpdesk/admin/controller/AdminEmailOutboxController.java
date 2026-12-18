package com.helpdesk.admin.controller;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.web.PageResponse;
import com.helpdesk.common.web.Paging;
import com.helpdesk.notification.dto.EmailOutboxDto;
import com.helpdesk.notification.entity.EmailStatus;
import com.helpdesk.notification.service.EmailOutboxAdminService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.Arrays;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/email-outbox")
@SecurityRequirement(name = "bearerAuth")
public class AdminEmailOutboxController {

	private final EmailOutboxAdminService service;

	public AdminEmailOutboxController(EmailOutboxAdminService service) {
		this.service = service;
	}

	@GetMapping
	public PageResponse<EmailOutboxDto> list(
			@RequestParam(name = "status", required = false) String status,
			@RequestParam(name = "page", required = false) String page,
			@RequestParam(name = "size", required = false) String size) {
		EmailStatus filter = status(status);
		Sort sort = Sort.by("createdAt").descending().and(Sort.by("id").descending());
		return PageResponse.of(service.list(filter, Paging.of(page, size, sort)));
	}

	@PostMapping("/{id:\\d+}/retry")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void retry(@AuthenticationPrincipal AuthUser actor, @PathVariable("id") Long id) {
		service.retry(actor, id);
	}

	private static EmailStatus status(String value) {
		if (value == null) {
			return null;
		}
		return Arrays.stream(EmailStatus.values())
				.filter(status -> status.name().equals(value))
				.findFirst()
				.orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
						"Неверное значение параметра status."));
	}
}
