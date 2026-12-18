package com.helpdesk.user.service;

import com.helpdesk.user.dto.UserConstraints;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Создает начального администратора, если активного администратора нет. */
@Slf4j
@Component
public class AdminBootstrapRunner implements ApplicationRunner {

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final Clock clock;
	private final String username;
	private final String password;
	private final String email;

	public AdminBootstrapRunner(UserRepository userRepository, PasswordEncoder passwordEncoder, Clock clock,
			@Value("${app.admin.username}") String username,
			@Value("${app.admin.password}") String password,
			@Value("${app.admin.email}") String email) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.clock = clock;
		this.username = username;
		this.password = password;
		this.email = email;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		if (userRepository.existsByRoleAndActiveTrue(UserRole.ADMIN)) {
			return;
		}
		if (username.isBlank() || password.isBlank() || email.isBlank()) {
			throw new IllegalStateException(
					"Нет активного администратора: задайте ADMIN_USERNAME, ADMIN_PASSWORD и ADMIN_EMAIL");
		}
		if (!UserConstraints.fitsBcrypt(password)) {
			throw new IllegalStateException("ADMIN_PASSWORD длиннее 72 байт");
		}
		String login = username.trim();
		if (userRepository.existsByUsernameIgnoreCase(login)) {
			throw new IllegalStateException(
					"Пользователь " + login + " существует, но не является активным администратором");
		}
		if (userRepository.existsByEmailIgnoreCase(email.trim())) {
			throw new IllegalStateException("Адрес " + email.trim() + " уже занят другим пользователем");
		}
		Instant now = Instant.now(clock);
		User admin = new User();
		admin.setUsername(login);
		admin.setPasswordHash(passwordEncoder.encode(password));
		admin.setFullName("Администратор");
		admin.setEmail(email.trim());
		admin.setRole(UserRole.ADMIN);
		admin.setActive(true);
		admin.setMustChangePassword(true);
		admin.setTokenVersion(0);
		admin.setCreatedAt(now);
		admin.setUpdatedAt(now);
		userRepository.save(admin);
		log.info("Создан начальный администратор {}", login);
	}
}
