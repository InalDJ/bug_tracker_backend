package com.helpdesk.routing.service;

import com.helpdesk.admin.service.SettingsService;
import com.helpdesk.catalog.entity.Category;
import com.helpdesk.catalog.entity.ExecutorGroup;
import com.helpdesk.catalog.repository.CategoryRepository;
import com.helpdesk.catalog.repository.ExecutorGroupRepository;
import com.helpdesk.routing.repository.RoutingCandidate;
import com.helpdesk.routing.repository.RoutingRepository;
import com.helpdesk.ticket.entity.Ticket;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Исполнитель из групп категории с наименьшей нагрузкой (раздел 9). */
@Component
public class LoadBalancedRoutingStrategy implements RoutingStrategy {

	private final RoutingRepository routingRepository;
	private final CategoryRepository categoryRepository;
	private final ExecutorGroupRepository groupRepository;
	private final SettingsService settings;

	public LoadBalancedRoutingStrategy(RoutingRepository routingRepository, CategoryRepository categoryRepository,
			ExecutorGroupRepository groupRepository, SettingsService settings) {
		this.routingRepository = routingRepository;
		this.categoryRepository = categoryRepository;
		this.groupRepository = groupRepository;
		this.settings = settings;
	}

	@Override
	public Optional<RoutingResult> findAssignee(Ticket ticket) {
		Long categoryId = ticket.getCategoryId();
		if (categoryId == null) {
			throw new IllegalArgumentException("У заявки нет категории");
		}
		List<Long> groupIds = groupIds(categoryId);
		if (groupIds.isEmpty()) {
			return Optional.empty();
		}
		int max = settings.maxAssignmentsPerExecutor();
		List<RoutingCandidate> candidates = routingRepository.lockCandidates(groupIds);
		if (candidates.isEmpty()) {
			return Optional.empty();
		}
		// нагрузка читается после получения блокировок
		Map<Long, Long> load = routingRepository.activeLoad(candidates.stream().map(RoutingCandidate::id).toList());
		return choose(candidates, load, max).map(this::result);
	}

	static Optional<RoutingCandidate> choose(List<RoutingCandidate> candidates, Map<Long, Long> load, int max) {
		Comparator<RoutingCandidate> order = Comparator
				.comparingLong((RoutingCandidate c) -> load.getOrDefault(c.id(), 0L))
				.thenComparing(RoutingCandidate::lastAssignedAt, Comparator.nullsFirst(Comparator.naturalOrder()))
				.thenComparingLong(RoutingCandidate::id);
		return candidates.stream().filter(c -> load.getOrDefault(c.id(), 0L) < max).min(order);
	}

	/** Группы категории; если у подкатегории их нет - группы родителя. */
	private List<Long> groupIds(long categoryId) {
		List<Long> groupIds = routingRepository.groupIdsForCategory(categoryId);
		if (!groupIds.isEmpty()) {
			return groupIds;
		}
		Long parentId = categoryRepository.findById(categoryId).map(Category::getParentId).orElse(null);
		return parentId == null ? groupIds : routingRepository.groupIdsForCategory(parentId);
	}

	private RoutingResult result(RoutingCandidate candidate) {
		String groupName = groupRepository.findById(candidate.groupId()).map(ExecutorGroup::getName).orElseThrow();
		return new RoutingResult(candidate.id(), candidate.fullName(), candidate.groupId(), groupName);
	}
}
