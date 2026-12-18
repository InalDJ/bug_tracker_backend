package com.helpdesk.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import com.helpdesk.user.service.AdminBootstrapRunner;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminBootstrapIT extends IntegrationTestBase {

	@Autowired
	private AdminBootstrapRunner runner;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Test
	void createsAdminOnce() {
		runner.run(null);

		assertThat(userRepository.findAll()).singleElement().satisfies(user -> {
			assertThat(user.getUsername()).isEqualTo("it-admin");
			assertThat(user.getRole()).isEqualTo(UserRole.ADMIN);
			assertThat(user.isActive()).isTrue();
			assertThat(user.isMustChangePassword()).isTrue();
			assertThat(passwordEncoder.matches("ItAdmin2026", user.getPasswordHash())).isTrue();
		});

		runner.run(null);

		assertThat(userRepository.count()).isEqualTo(1);
	}

	@Test
	void failsWhenUsernameBelongsToNonAdmin() {
		User requester = new User();
		requester.setUsername("it-admin");
		requester.setPasswordHash(passwordEncoder.encode("Requester2026"));
		requester.setFullName("Заявитель");
		requester.setEmail("it-admin@helpdesk.local");
		requester.setRole(UserRole.REQUESTER);
		requester.setActive(true);
		requester.setCreatedAt(Instant.now());
		requester.setUpdatedAt(Instant.now());
		userRepository.save(requester);

		assertThatThrownBy(() -> runner.run(null))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Пользователь it-admin существует, но не является активным администратором");
	}
}
