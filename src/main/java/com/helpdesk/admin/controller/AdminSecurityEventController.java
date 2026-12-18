package com.helpdesk.admin.controller;

import com.helpdesk.audit.dto.SecurityEventDto;
import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.common.web.PageResponse;
import com.helpdesk.common.web.Paging;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.time.LocalDate;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/security-events")
@SecurityRequirement(name = "bearerAuth")
public class AdminSecurityEventController {

	private final SecurityEventService securityEventService;

	public AdminSecurityEventController(SecurityEventService securityEventService) {
		this.securityEventService = securityEventService;
	}

	@GetMapping
	public PageResponse<SecurityEventDto> list(
			@RequestParam(name = "type", required = false) SecurityEventType type,
			@RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(name = "q", required = false) String q,
			@RequestParam(name = "page", required = false) String page,
			@RequestParam(name = "size", required = false) String size) {
		Sort sort = Sort.by("createdAt").descending().and(Sort.by("id").descending());
		return PageResponse.of(securityEventService.search(type, from, to, q, Paging.of(page, size, sort)));
	}
}
