package com.helpdesk.admin.controller;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.notification.dto.NotificationTemplateDto;
import com.helpdesk.notification.dto.TemplatePreviewResponse;
import com.helpdesk.notification.dto.TemplateUpdateRequest;
import com.helpdesk.notification.service.NotificationTemplateService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/notification-templates")
@SecurityRequirement(name = "bearerAuth")
public class AdminNotificationTemplateController {

	private final NotificationTemplateService service;

	public AdminNotificationTemplateController(NotificationTemplateService service) {
		this.service = service;
	}

	@GetMapping
	public List<NotificationTemplateDto> list() {
		return service.list();
	}

	@PutMapping("/{code}")
	public NotificationTemplateDto update(@AuthenticationPrincipal AuthUser actor,
			@PathVariable("code") String code, @RequestBody TemplateUpdateRequest request) {
		return service.update(actor, code, request);
	}

	@PostMapping("/{code}/preview")
	public TemplatePreviewResponse preview(@PathVariable("code") String code,
			@RequestBody TemplateUpdateRequest request) {
		return service.preview(code, request);
	}
}
