package com.helpdesk.admin.controller;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.catalog.dto.GroupDto;
import com.helpdesk.catalog.dto.GroupUpsertRequest;
import com.helpdesk.catalog.service.GroupService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/groups")
@SecurityRequirement(name = "bearerAuth")
public class AdminGroupController {

	private final GroupService groupService;

	public AdminGroupController(GroupService groupService) {
		this.groupService = groupService;
	}

	@GetMapping
	public List<GroupDto> list() {
		return groupService.list();
	}

	@PostMapping
	public ResponseEntity<GroupDto> create(@AuthenticationPrincipal AuthUser actor,
			@RequestBody GroupUpsertRequest request) {
		GroupDto created = groupService.create(actor, request);
		return ResponseEntity.created(URI.create("/api/admin/groups/" + created.id())).body(created);
	}

	@PutMapping("/{id}")
	public GroupDto update(@AuthenticationPrincipal AuthUser actor, @PathVariable("id") Long id,
			@RequestBody GroupUpsertRequest request) {
		return groupService.update(actor, id, request);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser actor, @PathVariable("id") Long id) {
		groupService.delete(actor, id);
		return ResponseEntity.noContent().build();
	}
}
