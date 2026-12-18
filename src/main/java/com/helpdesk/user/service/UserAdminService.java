package com.helpdesk.user.service;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.catalog.repository.ExecutorGroupRepository;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.ticket.service.TicketActionService;
import com.helpdesk.user.dto.PasswordResetResponse;
import com.helpdesk.user.dto.UserConstraints;
import com.helpdesk.user.dto.UserCreateRequest;
import com.helpdesk.user.dto.UserCreatedResponse;
import com.helpdesk.user.dto.UserDto;
import com.helpdesk.user.dto.UserUpdateRequest;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import com.helpdesk.user.repository.UserSpecifications;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAdminService {

	private final UserRepository userRepository;
	private final ExecutorGroupRepository groupRepository;
	private final PasswordEncoder passwordEncoder;
	private final TemporaryPasswordGenerator passwordGenerator;
	private final SecurityEventService securityEventService;
	private final TicketActionService ticketActionService;
	private final Clock clock;

	public UserAdminService(UserRepository userRepository, ExecutorGroupRepository groupRepository,
			PasswordEncoder passwordEncoder, TemporaryPasswordGenerator passwordGenerator,
			SecurityEventService securityEventService, TicketActionService ticketActionService, Clock clock) {
		this.userRepository = userRepository;
		this.groupRepository = groupRepository;
		this.passwordEncoder = passwordEncoder;
		this.passwordGenerator = passwordGenerator;
		this.securityEventService = securityEventService;
		this.ticketActionService = ticketActionService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Page<UserDto> list(String q, UserRole role, Boolean active, Pageable pageable) {
		List<Specification<User>> specifications = new ArrayList<>();
		if (q != null && !q.trim().isEmpty()) {
			specifications.add(UserSpecifications.text(q.trim()));
		}
		if (role != null) {
			specifications.add(UserSpecifications.role(role));
		}
		if (active != null) {
			specifications.add(UserSpecifications.active(active));
		}
		return userRepository.findAll(Specification.allOf(specifications), pageable).map(UserMapper::toDto);
	}

	@Transactional(readOnly = true)
	public UserDto get(Long id) {
		return UserMapper.toDto(find(id));
	}

	@Transactional
	public UserCreatedResponse create(AuthUser actor, UserCreateRequest request) {
		String username = request.username().trim();
		String fullName = request.fullName().trim();
		String email = request.email().trim();
		List<ExecutorGroup> groups = groups(request.groupIds());
		if (userRepository.existsByUsernameIgnoreCase(username)) {
			throw fieldProblem(HttpStatus.CONFLICT, "USERNAME_TAKEN", "Логин уже занят.", "username",
					"Логин уже занят");
		}
		if (userRepository.existsByEmailIgnoreCase(email)) {
			throw emailTaken();
		}
		checkMembership(request.role(), groups);

		String temporaryPassword = request.password() == null ? passwordGenerator.generate() : null;
		String password = temporaryPassword != null ? temporaryPassword : request.password();
		Instant now = clock.instant();
		User user = new User();
		user.setUsername(username);
		user.setPasswordHash(passwordEncoder.encode(password));
		user.setFullName(fullName);
		user.setEmail(email);
		user.setRole(request.role());
		user.setGroups(new HashSet<>(groups));
		user.setActive(true);
		user.setMustChangePassword(true);
		user.setTokenVersion(0);
		user.setCreatedAt(now);
		user.setUpdatedAt(now);
		User saved = userRepository.save(user);
		securityEventService.record(SecurityEventType.USER_CREATED, actor.username(), actor.id(),
				"Создан пользователь " + username + " (" + request.role() + ")");
		return new UserCreatedResponse(UserMapper.toDto(saved), temporaryPassword);
	}

	@Transactional
	public UserDto update(AuthUser actor, Long id, UserUpdateRequest request) {
		boolean mayLoseAdmin = request.role() != UserRole.ADMIN || !request.active();
		// Порядок блокировок: сначала администраторы по id, затем пользователь
		List<User> activeAdmins = mayLoseAdmin ? userRepository.lockActiveByRole(UserRole.ADMIN) : List.of();
		User user = findForUpdate(id);
		String fullName = request.fullName().trim();
		String email = request.email().trim();
		UserRole role = request.role();
		boolean active = request.active();
		List<ExecutorGroup> groups = groups(request.groupIds());
		if (userRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
			throw emailTaken();
		}
		checkLastAdmin(actor, user, role, active, activeAdmins);
		checkMembership(role, groups);

		boolean roleChanged = user.getRole() != role;
		boolean deactivated = user.isActive() && !active;
		List<String> changes = new ArrayList<>();
		if (roleChanged) {
			changes.add("роль " + user.getRole() + " -> " + role);
		}
		if (deactivated) {
			changes.add("деактивирован");
		}
		if (!user.isActive() && active) {
			changes.add("активирован");
		}
		String previousName = user.getFullName();
		user.setFullName(fullName);
		user.setEmail(email);
		user.setRole(role);
		user.setActive(active);
		user.getGroups().clear();
		user.getGroups().addAll(groups);
		user.setUpdatedAt(clock.instant());
		if (roleChanged || deactivated) {
			user.setTokenVersion(user.getTokenVersion() + 1);
		}
		boolean leavesAssignableRole = roleChanged && role != UserRole.EXECUTOR && role != UserRole.OPERATOR;
		if (deactivated || leavesAssignableRole) {
			ticketActionService.unassignUser(user.getId(), previousName, actor.id());
		}
		securityEventService.record(SecurityEventType.USER_UPDATED,actor.username(), actor.id(),
				"Пользователь " + user.getUsername() + ": "
						+ (changes.isEmpty() ? "изменены данные" : String.join("; ", changes)));
		return UserMapper.toDto(user);
	}

	@Transactional
	public PasswordResetResponse resetPassword(AuthUser actor, Long id) {
		User user = findForUpdate(id);
		String temporaryPassword = passwordGenerator.generate();
		user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
		user.setMustChangePassword(true);
		user.setTokenVersion(user.getTokenVersion() + 1);
		user.setUpdatedAt(clock.instant());
		securityEventService.record(SecurityEventType.PASSWORD_RESET, actor.username(), actor.id(),
				"Сброшен пароль пользователя " + user.getUsername());
		return new PasswordResetResponse(temporaryPassword);
	}

	private User find(Long id) {
		return userRepository.findById(id).orElseThrow(UserAdminService::notFound);
	}

	private User findForUpdate(Long id) {
		return userRepository.findByIdForUpdate(id).orElseThrow(UserAdminService::notFound);
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Ресурс не найден.");
	}

	private List<ExecutorGroup> groups(List<Long> groupIds) {
		List<Long> ids = groupIds.stream().distinct().toList();
		List<ExecutorGroup> found = groupRepository.findAllById(ids);
		if (found.size() < ids.size()) {
			throw fieldProblem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Проверьте введенные данные.", "groupIds",
					UserConstraints.GROUP_MSG);
		}
		return found;
	}

	private void checkLastAdmin(AuthUser actor, User user, UserRole role, boolean active, List<User> activeAdmins) {
		boolean self = user.getId().equals(actor.id());
		if (self && !active) {
			throw lastAdmin("active", "Нельзя деактивировать собственную учетную запись");
		}
		if (self && role != UserRole.ADMIN) {
			throw lastAdmin("role", "Нельзя изменить собственную роль");
		}
		boolean losesAdmin = user.isActive() && user.getRole() == UserRole.ADMIN
				&& (!active || role != UserRole.ADMIN);
		// Блокировка строк администраторов защищает от одновременного снятия последних двух
		if (losesAdmin && activeAdmins.stream().allMatch(admin -> admin.getId().equals(user.getId()))) {
			throw lastAdmin(active ? "role" : "active", "В системе должен остаться активный администратор");
		}
	}

	private static void checkMembership(UserRole role, List<ExecutorGroup> groups) {
		if (!groups.isEmpty() && role != UserRole.EXECUTOR) {
			throw fieldProblem(HttpStatus.UNPROCESSABLE_CONTENT, "MEMBER_NOT_EXECUTOR",
					"В группы можно включить только исполнителя.", "groupIds",
					"В группы можно включить только исполнителя");
		}
	}

	private static ApiException emailTaken() {
		return fieldProblem(HttpStatus.CONFLICT, "EMAIL_TAKEN", "E-mail уже используется.", "email",
				"E-mail уже используется");
	}

	private static ApiException lastAdmin(String field, String message) {
		return fieldProblem(HttpStatus.CONFLICT, "LAST_ADMIN", message + ".", field, message);
	}

	private static ApiException fieldProblem(HttpStatus status, String code, String detail, String field,
			String message) {
		return new ApiException(status, code, detail, List.of(new ApiFieldError(field, message)));
	}
}
