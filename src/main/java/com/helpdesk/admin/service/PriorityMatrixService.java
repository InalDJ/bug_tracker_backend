package com.helpdesk.admin.service;

import com.helpdesk.admin.dto.PriorityMatrixDto;
import com.helpdesk.admin.dto.PriorityMatrixEntry;
import com.helpdesk.admin.repository.PriorityMatrixRepository;
import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PriorityMatrixService {

	private static final int CELLS = 9;

	private final PriorityMatrixRepository repository;
	private final SecurityEventService securityEventService;

	public PriorityMatrixService(PriorityMatrixRepository repository, SecurityEventService securityEventService) {
		this.repository = repository;
		this.securityEventService = securityEventService;
	}

	@Transactional(readOnly = true)
	public PriorityMatrixDto get() {
		return new PriorityMatrixDto(repository.findAll());
	}

	@Transactional
	public PriorityMatrixDto update(AuthUser actor, PriorityMatrixDto dto) {
		if (!complete(dto.entries())) {
			throw Problems.validation(
					List.of(new ApiFieldError("entries", "Матрица должна содержать 9 ячеек с приоритетом")));
		}
		repository.saveAll(dto.entries());
		securityEventService.record(SecurityEventType.SETTINGS_CHANGED, actor.username(), actor.id(),
				"Изменена матрица приоритетов");
		return get();
	}

	private static boolean complete(List<PriorityMatrixEntry> entries) {
		if (entries == null || entries.size() != CELLS) {
			return false;
		}
		Set<String> pairs = new HashSet<>();
		for (PriorityMatrixEntry entry : entries) {
			if (entry == null || entry.impact() == null || entry.urgency() == null || entry.priority() == null
					|| !pairs.add(entry.impact() + ":" + entry.urgency())) {
				return false;
			}
		}
		return true;
	}
}
