package com.helpdesk.admin.controller;

import com.helpdesk.admin.dto.PriorityMatrixDto;
import com.helpdesk.admin.dto.SettingsDto;
import com.helpdesk.admin.service.PriorityMatrixService;
import com.helpdesk.admin.service.SettingsService;
import com.helpdesk.auth.security.AuthUser;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@SecurityRequirement(name = "bearerAuth")
public class AdminSettingsController {

	private final SettingsService settingsService;
	private final PriorityMatrixService priorityMatrixService;

	public AdminSettingsController(SettingsService settingsService, PriorityMatrixService priorityMatrixService) {
		this.settingsService = settingsService;
		this.priorityMatrixService = priorityMatrixService;
	}

	@GetMapping("/settings")
	public SettingsDto settings() {
		return settingsService.get();
	}

	@PutMapping("/settings")
	public SettingsDto updateSettings(@AuthenticationPrincipal AuthUser actor, @RequestBody SettingsDto dto) {
		return settingsService.update(actor, dto);
	}

	@GetMapping("/priority-matrix")
	public PriorityMatrixDto priorityMatrix() {
		return priorityMatrixService.get();
	}

	@PutMapping("/priority-matrix")
	public PriorityMatrixDto updatePriorityMatrix(@AuthenticationPrincipal AuthUser actor,
			@RequestBody PriorityMatrixDto dto) {
		return priorityMatrixService.update(actor, dto);
	}
}
