package com.helpdesk.ticket.service;

import com.helpdesk.common.exception.ApiException;
import com.helpdesk.user.entity.UserRole;
import java.util.Set;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

public final class TicketSort {

	private static final Set<String> FIELDS =
			Set.of("id", "createdAt", "priority", "status", "updatedAt", "resolutionDueAt");

	private TicketSort() {
	}

	public static Sort resolve(String sortBy, String sortDir, UserRole role) {
		if (sortDir != null && !sortDir.equals("asc") && !sortDir.equals("desc")) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Неверное значение параметра sortDir.");
		}
		if (sortBy == null) {
			return TicketAccessPolicy.isStaff(role)
					? Sort.by(Sort.Order.desc("priority"), Sort.Order.asc("createdAt"), Sort.Order.asc("id"))
					: Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
		}
		if (!FIELDS.contains(sortBy)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT_FIELD",
					"Сортировка по полю " + sortBy + " не поддерживается.");
		}
		Sort.Direction direction = "desc".equals(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
		Sort sort = Sort.by(direction, sortBy);
		return sortBy.equals("id") ? sort : sort.and(Sort.by(Sort.Direction.ASC, "id"));
	}
}
