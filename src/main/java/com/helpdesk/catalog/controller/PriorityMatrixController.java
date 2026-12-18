package com.helpdesk.catalog.controller;

import com.helpdesk.admin.dto.PriorityMatrixDto;
import com.helpdesk.admin.service.PriorityMatrixService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/priority-matrix")
@SecurityRequirement(name = "bearerAuth")
public class PriorityMatrixController {

	private final PriorityMatrixService priorityMatrixService;

	public PriorityMatrixController(PriorityMatrixService priorityMatrixService) {
		this.priorityMatrixService = priorityMatrixService;
	}

	@GetMapping
	public PriorityMatrixDto get() {
		return priorityMatrixService.get();
	}
}
