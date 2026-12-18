package com.helpdesk.auth.controller;

import com.helpdesk.auth.dto.ChangePasswordRequest;
import com.helpdesk.auth.dto.LoginRequest;
import com.helpdesk.auth.dto.LoginResponse;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.auth.service.AuthService;
import com.helpdesk.user.dto.UserDto;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService authService;

	public AuthController(AuthService authService) {
		this.authService = authService;
	}

	@PostMapping("/login")
	public LoginResponse login(@Valid @RequestBody LoginRequest request) {
		return authService.login(request);
	}

	@GetMapping("/me")
	@SecurityRequirement(name = "bearerAuth")
	public UserDto me(@AuthenticationPrincipal AuthUser principal) {
		return authService.me(principal);
	}

	@PostMapping("/change-password")
	@SecurityRequirement(name = "bearerAuth")
	public LoginResponse changePassword(@AuthenticationPrincipal AuthUser principal,
			@Valid @RequestBody ChangePasswordRequest request) {
		return authService.changePassword(principal, request);
	}
}
