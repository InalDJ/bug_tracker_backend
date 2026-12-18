package com.helpdesk.notification.controller;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.web.PageResponse;
import com.helpdesk.common.web.Paging;
import com.helpdesk.common.web.RequestParams;
import com.helpdesk.notification.dto.NotificationDto;
import com.helpdesk.notification.dto.UnreadCountDto;
import com.helpdesk.notification.service.InAppNotificationService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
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
@RequestMapping("/api/notifications")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

	private final InAppNotificationService service;

	public NotificationController(InAppNotificationService service) {
		this.service = service;
	}

	@GetMapping
	public PageResponse<NotificationDto> list(@AuthenticationPrincipal AuthUser user,
			@RequestParam(name = "unreadOnly", required = false) String unreadOnly,
			@RequestParam(name = "page", required = false) String page,
			@RequestParam(name = "size", required = false) String size) {
		boolean unread = Boolean.TRUE.equals(RequestParams.strictBoolean("unreadOnly", unreadOnly));
		Sort sort = Sort.by("createdAt").descending().and(Sort.by("id").descending());
		return PageResponse.of(service.list(user, unread, Paging.of(page, size, sort)));
	}

	@GetMapping("/unread-count")
	public UnreadCountDto unreadCount(@AuthenticationPrincipal AuthUser user) {
		return new UnreadCountDto(service.unreadCount(user));
	}

	@PostMapping("/{id:\\d+}/read")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void read(@AuthenticationPrincipal AuthUser user, @PathVariable("id") Long id) {
		service.read(user, id);
	}

	@PostMapping("/read-all")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void readAll(@AuthenticationPrincipal AuthUser user) {
		service.readAll(user);
	}
}
