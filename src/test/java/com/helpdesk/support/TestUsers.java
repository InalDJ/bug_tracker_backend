package com.helpdesk.support;

import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.util.Locale;
import java.util.Optional;
import org.mockito.Mockito;

public final class TestUsers {

	private TestUsers() {
	}

	// userRepository - мок Mockito
	public static User register(UserRepository userRepository, long id, UserRole role, boolean mustChangePassword) {
		User user = new User();
		user.setId(id);
		user.setUsername(role.name().toLowerCase(Locale.ROOT));
		user.setRole(role);
		user.setActive(true);
		user.setMustChangePassword(mustChangePassword);
		Mockito.when(userRepository.findById(id)).thenReturn(Optional.of(user));
		return user;
	}
}
