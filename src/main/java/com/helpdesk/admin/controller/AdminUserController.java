package com.helpdesk.admin.controller;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.web.PageResponse;
import com.helpdesk.common.web.Paging;
import com.helpdesk.common.web.RequestParams;
import com.helpdesk.user.dto.PasswordResetResponse;
import com.helpdesk.user.dto.UserCreateRequest;
import com.helpdesk.user.dto.UserCreatedResponse;
import com.helpdesk.user.dto.UserDto;
import com.helpdesk.user.dto.UserUpdateRequest;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.service.UserAdminService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
@SecurityRequirement(name = "bearerAuth")
public class AdminUserController {

	private final UserAdminService userAdminService;

	public AdminUserController(UserAdminService userAdminService) {
		this.userAdminService = userAdminService;
	}

	@GetMapping
	public PageResponse<UserDto> list(@RequestParam(name = "q", required = false) String q,
			@RequestParam(name = "role", required = false) UserRole role,
			@RequestParam(name = "active", required = false) String active,
			@RequestParam(name = "page", required = false) String page,
			@RequestParam(name = "size", required = false) String size) {
		Boolean activeFilter = RequestParams.strictBoolean("active", active);
		Sort sort = Sort.by("fullName").ascending().and(Sort.by("id").ascending());
		return PageResponse.of(userAdminService.list(q, role, activeFilter, Paging.of(page, size, sort)));
	}

	@PostMapping
	public ResponseEntity<UserCreatedResponse> create(@AuthenticationPrincipal AuthUser actor,
			@Valid @RequestBody UserCreateRequest request) {
		UserCreatedResponse created = userAdminService.create(actor, request);
		return ResponseEntity.created(URI.create("/api/admin/users/" + created.user().id())).body(created);
	}

	@GetMapping("/{id}")
	public UserDto get(@PathVariable("id") Long id) {
		return userAdminService.get(id);
	}

	@PutMapping("/{id}")
	public UserDto update(@AuthenticationPrincipal AuthUser actor, @PathVariable("id") Long id,
			@Valid @RequestBody UserUpdateRequest request) {
		return userAdminService.update(actor, id, request);
	}

	@PostMapping("/{id}/reset-password")
	public PasswordResetResponse resetPassword(@AuthenticationPrincipal AuthUser actor, @PathVariable("id") Long id) {
		return userAdminService.resetPassword(actor, id);
	}
}
