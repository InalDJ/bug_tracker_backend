package com.helpdesk.user.service;

import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.user.dto.GroupRefDto;
import com.helpdesk.user.dto.UserDto;
import com.helpdesk.user.entity.User;
import java.util.Comparator;
import java.util.List;

public final class UserMapper {

	private UserMapper() {
	}

	public static UserDto toDto(User user) {
		List<GroupRefDto> groups = user.getGroups().stream()
				.sorted(Comparator.comparing(ExecutorGroup::getId))
				.map(group -> new GroupRefDto(group.getId(), group.getName()))
				.toList();
		return new UserDto(user.getId(), user.getUsername(), user.getFullName(), user.getEmail(), user.getRole(),
				user.isActive(), user.isMustChangePassword(), user.getCreatedAt(), user.getLastLoginAt(), groups);
	}
}
