package com.helpdesk.catalog.controller;

import com.helpdesk.catalog.dto.GroupDto;
import com.helpdesk.catalog.service.GroupService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/groups")
@SecurityRequirement(name = "bearerAuth")
public class GroupController {

	private final GroupService groupService;

	public GroupController(GroupService groupService) {
		this.groupService = groupService;
	}

	@GetMapping
	public List<GroupDto> list() {
		return groupService.list();
	}
}
