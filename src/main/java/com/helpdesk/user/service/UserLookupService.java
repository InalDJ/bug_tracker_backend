package com.helpdesk.user.service;

import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.common.util.RuCollation;
import com.helpdesk.user.dto.UserLookupDto;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import com.helpdesk.user.repository.UserSpecifications;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserLookupService {

	private static final Comparator<User> BY_FULL_NAME =
			Comparator.comparing(User::getFullName, RuCollation.ORDER).thenComparing(User::getId);

	private final UserRepository userRepository;

	public UserLookupService(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	@Transactional(readOnly = true)
	public List<UserLookupDto> lookup(List<UserRole> roles, Boolean active, Long groupId) {
		List<Specification<User>> filters = new ArrayList<>();
		if (roles != null && !roles.isEmpty()) {
			filters.add(UserSpecifications.roleIn(roles));
		}
		if (active != null) {
			filters.add(UserSpecifications.active(active));
		}
		if (groupId != null) {
			filters.add(UserSpecifications.memberOf(groupId));
		}
		return userRepository.findAll(Specification.allOf(filters)).stream()
				.sorted(BY_FULL_NAME)
				.map(user -> new UserLookupDto(user.getId(), user.getFullName(), user.getRole(),
						user.getGroups().stream().map(ExecutorGroup::getId).sorted().toList()))
				.toList();
	}
}
