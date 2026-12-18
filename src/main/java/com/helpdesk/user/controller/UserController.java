package com.helpdesk.user.controller;

import com.helpdesk.common.web.RequestParams;
import com.helpdesk.user.dto.UserLookupDto;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.service.UserLookupService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@SecurityRequirement(name = "bearerAuth")
public class UserController {

	private final UserLookupService userLookupService;

	public UserController(UserLookupService userLookupService) {
		this.userLookupService = userLookupService;
	}

	@GetMapping
	public List<UserLookupDto> list(@RequestParam(name = "role", required = false) List<UserRole> roles,
			@RequestParam(name = "active", required = false) String active,
			@RequestParam(name = "groupId", required = false) Long groupId) {
		return userLookupService.lookup(roles, RequestParams.strictBoolean("active", active), groupId);
	}
}
