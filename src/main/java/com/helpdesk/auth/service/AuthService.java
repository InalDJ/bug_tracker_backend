package com.helpdesk.auth.service;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.dto.ChangePasswordRequest;
import com.helpdesk.auth.dto.LoginRequest;
import com.helpdesk.auth.dto.LoginResponse;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.user.dto.UserConstraints;
import com.helpdesk.user.dto.UserDto;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.repository.UserRepository;
import com.helpdesk.user.service.UserMapper;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	private static final String TOKEN_TYPE = "Bearer";

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final LoginAttemptService loginAttemptService;
	private final SecurityEventService securityEventService;
	private final Clock clock;
	// Хеш для несуществующего логина: время ответа не выдает наличие учетной записи
	private final String dummyHash;

	public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
			LoginAttemptService loginAttemptService, SecurityEventService securityEventService, Clock clock) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.loginAttemptService = loginAttemptService;
		this.securityEventService = securityEventService;
		this.clock = clock;
		this.dummyHash = passwordEncoder.encode("dummy-password");
	}

	// События LOGIN_FAILURE/LOGIN_LOCKED фиксируются вместе с транзакцией
	@Transactional(noRollbackFor = ApiException.class)
	public LoginResponse login(LoginRequest request) {
		String username = request.username().trim();
		loginAttemptService.checkNotLocked(username);
		User user = userRepository.findByUsernameIgnoreCase(username).orElse(null);
		// Слишком длинный для BCrypt пароль не совпадает ни с чем и в encoder не передается
		boolean fits = UserConstraints.fitsBcrypt(request.password());
		boolean ok;
		if (user != null) {
			ok = fits && passwordEncoder.matches(request.password(), user.getPasswordHash());
		} else {
			if (fits) {
				passwordEncoder.matches(request.password(), dummyHash);
			}
			ok = false;
		}
		if (!ok || !user.isActive()) {
			securityEventService.record(SecurityEventType.LOGIN_FAILURE, username, user != null ? user.getId() : null,
					ok ? "Учетная запись отключена" : "Неверный логин или пароль");
			throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Неверный логин или пароль");
		}
		user.setLastLoginAt(clock.instant());
		securityEventService.record(SecurityEventType.LOGIN_SUCCESS, user.getUsername(), user.getId(), null);
		return response(user);
	}

	@Transactional(readOnly = true)
	public UserDto me(AuthUser principal) {
		return UserMapper.toDto(load(principal));
	}

	@Transactional
	public LoginResponse changePassword(AuthUser principal, ChangePasswordRequest request) {
		User user = loadForUpdate(principal);
		if (!UserConstraints.fitsBcrypt(request.currentPassword())
				|| !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_CURRENT_PASSWORD",
					"Текущий пароль указан неверно.");
		}
		user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
		user.setMustChangePassword(false);
		user.setTokenVersion(user.getTokenVersion() + 1);
		user.setUpdatedAt(clock.instant());
		securityEventService.record(SecurityEventType.PASSWORD_CHANGED, user.getUsername(), user.getId(), null);
		return response(user);
	}

	private User load(AuthUser principal) {
		return userRepository.findById(principal.id()).orElseThrow(AuthService::unauthorized);
	}

	private User loadForUpdate(AuthUser principal) {
		return userRepository.findByIdForUpdate(principal.id()).orElseThrow(AuthService::unauthorized);
	}

	private static ApiException unauthorized() {
		return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Требуется вход в систему.");
	}

	private LoginResponse response(User user) {
		JwtService.IssuedToken issued = jwtService.issue(user);
		return new LoginResponse(issued.token(), TOKEN_TYPE, issued.expiresAt(), UserMapper.toDto(user));
	}
}
