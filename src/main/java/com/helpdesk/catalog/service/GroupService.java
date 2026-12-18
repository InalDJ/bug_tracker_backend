package com.helpdesk.catalog.service;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.catalog.dto.GroupDto;
import com.helpdesk.catalog.dto.GroupUpsertRequest;
import com.helpdesk.catalog.entity.Category;
import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.catalog.repository.CategoryRepository;
import com.helpdesk.catalog.repository.ExecutorGroupRepository;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.common.util.RuCollation;
import com.helpdesk.common.util.TextRules;
import com.helpdesk.user.dto.UserShortDto;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupService {

	private static final int MAX_NAME = 100;
	private static final Comparator<ExecutorGroup> BY_NAME =
			Comparator.comparing(ExecutorGroup::getName, RuCollation.ORDER).thenComparing(ExecutorGroup::getId);
	private static final Comparator<User> BY_FULL_NAME =
			Comparator.comparing(User::getFullName, RuCollation.ORDER).thenComparing(User::getId);

	private final ExecutorGroupRepository groupRepository;
	private final CategoryRepository categoryRepository;
	private final UserRepository userRepository;
	private final SecurityEventService securityEventService;
	private final Clock clock;

	public GroupService(ExecutorGroupRepository groupRepository, CategoryRepository categoryRepository,
			UserRepository userRepository, SecurityEventService securityEventService, Clock clock) {
		this.groupRepository = groupRepository;
		this.categoryRepository = categoryRepository;
		this.userRepository = userRepository;
		this.securityEventService = securityEventService;
		this.clock = clock;
	}

	private record Checked(String name, List<User> members, List<Category> categories) {
	}

	@Transactional(readOnly = true)
	public List<GroupDto> list() {
		Map<Long, List<User>> members = new HashMap<>();
		for (User user : userRepository.findByGroupsIsNotEmpty()) {
			for (ExecutorGroup group : user.getGroups()) {
				members.computeIfAbsent(group.getId(), id -> new ArrayList<>()).add(user);
			}
		}
		return groupRepository.findAll().stream()
				.sorted(BY_NAME)
				.map(group -> toDto(group, members.getOrDefault(group.getId(), List.of()), group.getCategories()))
				.toList();
	}

	@Transactional
	public GroupDto create(AuthUser actor, GroupUpsertRequest request) {
		Checked checked = check(null, request);
		ExecutorGroup group = new ExecutorGroup();
		group.setName(checked.name());
		group.setCreatedAt(clock.instant());
		return save(actor, groupRepository.save(group), checked, "создана");
	}

	@Transactional
	public GroupDto update(AuthUser actor, Long id, GroupUpsertRequest request) {
		ExecutorGroup group = find(id);
		Checked checked = check(id, request);
		group.setName(checked.name());
		return save(actor, groupRepository.save(group), checked, "изменена");
	}

	@Transactional
	public void delete(AuthUser actor, Long id) {
		ExecutorGroup group = find(id);
		if (groupRepository.countOpenTickets(id) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "GROUP_IN_USE",
					"Группу нельзя удалить: есть незакрытые заявки группы.");
		}
		groupRepository.delete(group);
		audit(actor, "Группа «" + group.getName() + "» удалена");
	}

	private ExecutorGroup find(Long id) {
		return groupRepository.findById(id).orElseThrow(Problems::notFound);
	}

	private GroupDto save(AuthUser actor, ExecutorGroup group, Checked checked, String action) {
		group.getCategories().clear();
		group.getCategories().addAll(checked.categories());
		Set<Long> memberIds = checked.members().stream().map(User::getId).collect(Collectors.toSet());
		for (User user : userRepository.findByGroups_Id(group.getId())) {
			if (!memberIds.contains(user.getId())) {
				user.getGroups().removeIf(g -> g.getId().equals(group.getId()));
			}
		}
		for (User user : checked.members()) {
			user.getGroups().add(group);
		}
		audit(actor, "Группа «" + checked.name() + "» " + action);
		return toDto(group, checked.members(), checked.categories());
	}

	// Проверки до изменения сущностей
	private Checked check(Long id, GroupUpsertRequest request) {
		List<ApiFieldError> errors = new ArrayList<>();
		String name = request.name() == null ? "" : request.name().trim();
		if (name.isEmpty() || name.length() > MAX_NAME) {
			errors.add(new ApiFieldError("name", "Название: от 1 до 100 символов"));
		} else if (!TextRules.isSingleLine(request.name())) {
			errors.add(new ApiFieldError("name", "Недопустимые символы"));
		}
		List<User> members = findAll(userRepository, request.memberIds());
		if (members == null) {
			errors.add(new ApiFieldError("memberIds", "Пользователь не найден"));
		}
		List<Category> categories = findAll(categoryRepository, request.categoryIds());
		if (categories == null) {
			errors.add(new ApiFieldError("categoryIds", "Категория не найдена"));
		}
		if (!errors.isEmpty()) {
			throw Problems.validation(errors);
		}
		if (groupRepository.findAll().stream().anyMatch(g -> !g.getId().equals(id)
				&& g.getName().trim().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT)))) {
			throw Problems.field(HttpStatus.CONFLICT, "GROUP_NAME_TAKEN", "Группа с таким названием уже есть.",
					"name", "Группа с таким названием уже есть");
		}
		String notExecutors = members.stream()
				.filter(user -> user.getRole() != UserRole.EXECUTOR)
				.sorted(Comparator.comparing(User::getId))
				.map(User::getFullName)
				.collect(Collectors.joining(", "));
		if (!notExecutors.isEmpty()) {
			throw Problems.field(HttpStatus.UNPROCESSABLE_CONTENT, "MEMBER_NOT_EXECUTOR",
					"В группы можно включить только исполнителя.", "memberIds", "Только исполнители: " + notExecutors);
		}
		return new Checked(name, members, categories);
	}

	// null, если список не задан, содержит null или несуществующий id
	private static <T> List<T> findAll(JpaRepository<T, Long> repository, List<Long> ids) {
		if (ids == null || ids.stream().anyMatch(Objects::isNull)) {
			return null;
		}
		Set<Long> distinct = new HashSet<>(ids);
		List<T> found = repository.findAllById(distinct);
		return found.size() == distinct.size() ? found : null;
	}

	private void audit(AuthUser actor, String details) {
		securityEventService.record(SecurityEventType.SETTINGS_CHANGED, actor.username(), actor.id(), details);
	}

	private static GroupDto toDto(ExecutorGroup group, Collection<User> members, Collection<Category> categories) {
		return new GroupDto(group.getId(), group.getName(),
				members.stream()
						.sorted(BY_FULL_NAME)
						.map(user -> new UserShortDto(user.getId(), user.getFullName(), user.getRole()))
						.toList(),
				categories.stream().map(Category::getId).sorted().toList());
	}
}
