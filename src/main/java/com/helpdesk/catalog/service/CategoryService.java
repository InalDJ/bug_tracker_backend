package com.helpdesk.catalog.service;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.catalog.dto.CategoryDto;
import com.helpdesk.catalog.dto.CategoryUpsertRequest;
import com.helpdesk.catalog.entity.Category;
import com.helpdesk.catalog.repository.CategoryGroupLink;
import com.helpdesk.catalog.repository.CategoryRepository;
import com.helpdesk.catalog.repository.ExecutorGroupRepository;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.common.util.RuCollation;
import com.helpdesk.common.util.TextRules;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

	private static final int MAX_NAME = 100;
	private static final int MAX_MINUTES = 525600;
	private static final Comparator<Category> BY_NAME =
			Comparator.comparing(Category::getName, RuCollation.ORDER).thenComparing(Category::getId);

	private final CategoryRepository categoryRepository;
	private final ExecutorGroupRepository groupRepository;
	private final SecurityEventService securityEventService;
	private final Clock clock;

	public CategoryService(CategoryRepository categoryRepository, ExecutorGroupRepository groupRepository,
			SecurityEventService securityEventService, Clock clock) {
		this.categoryRepository = categoryRepository;
		this.groupRepository = groupRepository;
		this.securityEventService = securityEventService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<CategoryDto> tree(boolean includeInactive) {
		List<Category> visible = categoryRepository.findAll().stream()
				.filter(category -> includeInactive || category.isActive())
				.sorted(BY_NAME)
				.toList();
		Map<Long, List<Long>> groupIds = new HashMap<>();
		for (CategoryGroupLink link : groupRepository.findCategoryLinks()) {
			groupIds.computeIfAbsent(link.categoryId(), id -> new ArrayList<>()).add(link.groupId());
		}
		Map<Long, List<Category>> children = visible.stream()
				.filter(category -> category.getParentId() != null)
				.collect(Collectors.groupingBy(Category::getParentId));
		return visible.stream()
				.filter(category -> category.getParentId() == null)
				.map(root -> toDto(root, root, groupIds, children.getOrDefault(root.getId(), List.of()).stream()
						.map(child -> toDto(child, root, groupIds, List.of()))
						.toList()))
				.toList();
	}

	@Transactional
	public CategoryDto create(AuthUser actor, CategoryUpsertRequest request) {
		String name = check(null, request);
		Category category = new Category();
		category.setCreatedAt(clock.instant());
		apply(category, name, request);
		Category saved = categoryRepository.save(category);
		audit(actor, "Категория «" + name + "» создана");
		return node(saved.getId());
	}

	@Transactional
	public CategoryDto update(AuthUser actor, Long id, CategoryUpsertRequest request) {
		Category category = find(id);
		String name = check(id, request);
		apply(category, name, request);
		categoryRepository.save(category);
		audit(actor, "Категория «" + name + "» изменена");
		return node(id);
	}

	@Transactional
	public void delete(AuthUser actor, Long id) {
		Category category = find(id);
		if (categoryRepository.countUsages(id) > 0) {
			throw new ApiException(HttpStatus.CONFLICT, "CATEGORY_IN_USE",
					"Категорию нельзя удалить: есть заявки или подкатегории.");
		}
		categoryRepository.delete(category);
		audit(actor, "Категория «" + category.getName() + "» удалена");
	}

	private Category find(Long id) {
		return categoryRepository.findById(id).orElseThrow(Problems::notFound);
	}

	// Проверки до изменения сущности; возвращает название без крайних пробелов
	private String check(Long id, CategoryUpsertRequest request) {
		List<ApiFieldError> errors = new ArrayList<>();
		String name = request.name() == null ? "" : request.name().trim();
		if (name.isEmpty() || name.length() > MAX_NAME) {
			errors.add(new ApiFieldError("name", "Название: от 1 до 100 символов"));
		} else if (!TextRules.isSingleLine(request.name())) {
			errors.add(new ApiFieldError("name", "Недопустимые символы"));
		}
		Long parentId = request.parentId();
		Category parent = parentId == null ? null : categoryRepository.findById(parentId).orElse(null);
		if (parentId != null && parent == null) {
			errors.add(new ApiFieldError("parentId", "Категория не найдена"));
		}
		validateSla(request, errors);
		if (request.active() == null) {
			errors.add(new ApiFieldError("active", "Укажите статус"));
		}
		if (!errors.isEmpty()) {
			throw Problems.validation(errors);
		}
		String key = name.toLowerCase(Locale.ROOT);
		List<Category> siblings = parentId == null ? categoryRepository.findByParentIdIsNull()
				: categoryRepository.findByParentId(parentId);
		if (siblings.stream()
				.anyMatch(c -> !c.getId().equals(id) && c.getName().trim().toLowerCase(Locale.ROOT).equals(key))) {
			throw Problems.field(HttpStatus.CONFLICT, "CATEGORY_NAME_TAKEN", "Категория с таким названием уже есть.",
					"name", "Категория с таким названием уже есть");
		}
		if (parent != null && (parent.getParentId() != null || parentId.equals(id)
				|| (id != null && categoryRepository.existsByParentId(id)))) {
			throw Problems.field(HttpStatus.UNPROCESSABLE_CONTENT, "CATEGORY_DEPTH_EXCEEDED",
					"Допускаются только два уровня категорий.", "parentId", "Допускаются только два уровня");
		}
		return name;
	}

	private static void validateSla(CategoryUpsertRequest request, List<ApiFieldError> errors) {
		Integer response = request.slaResponseMinutes();
		Integer resolution = request.slaResolutionMinutes();
		if (request.parentId() == null) {
			if (response == null) {
				errors.add(new ApiFieldError("slaResponseMinutes", "Укажите норматив"));
			}
			if (resolution == null) {
				errors.add(new ApiFieldError("slaResolutionMinutes", "Укажите норматив"));
			}
		} else if ((response == null) != (resolution == null)) {
			errors.add(new ApiFieldError(response == null ? "slaResponseMinutes" : "slaResolutionMinutes",
					"Укажите оба норматива или наследуйте оба"));
		}
		if (response != null && !inRange(response)) {
			errors.add(new ApiFieldError("slaResponseMinutes", "От 1 минуты до 365 дней"));
		}
		if (resolution != null && !inRange(resolution)) {
			errors.add(new ApiFieldError("slaResolutionMinutes", "От 1 минуты до 365 дней"));
		}
		if (response != null && resolution != null && inRange(response) && inRange(resolution)
				&& resolution < response) {
			errors.add(new ApiFieldError("slaResolutionMinutes", "Норматив решения не меньше норматива реакции"));
		}
	}

	private static boolean inRange(int minutes) {
		return minutes >= 1 && minutes <= MAX_MINUTES;
	}

	private void apply(Category category, String name, CategoryUpsertRequest request) {
		Instant now = clock.instant();
		category.setName(name);
		category.setParentId(request.parentId());
		category.setSlaResponseMinutes(request.slaResponseMinutes());
		category.setSlaResolutionMinutes(request.slaResolutionMinutes());
		category.setDefaultPriority(request.defaultPriority());
		category.setActive(request.active());
		category.setUpdatedAt(now);
	}

	private CategoryDto node(Long id) {
		return tree(true).stream()
				.flatMap(root -> Stream.concat(Stream.of(root), root.children().stream()))
				.filter(dto -> dto.id().equals(id))
				.findFirst()
				.orElseThrow(Problems::notFound);
	}

	private void audit(AuthUser actor, String details) {
		securityEventService.record(SecurityEventType.SETTINGS_CHANGED, actor.username(), actor.id(), details);
	}

	private static CategoryDto toDto(Category category, Category root, Map<Long, List<Long>> groupIds,
			List<CategoryDto> children) {
		Integer response = category.getSlaResponseMinutes();
		Integer resolution = category.getSlaResolutionMinutes();
		return new CategoryDto(category.getId(), category.getName(), category.getParentId(), category.isActive(),
				response, resolution,
				response != null ? response : root.getSlaResponseMinutes(),
				resolution != null ? resolution : root.getSlaResolutionMinutes(),
				category.getDefaultPriority(),
				groupIds.getOrDefault(category.getId(), List.of()).stream().sorted().toList(),
				children);
	}
}
