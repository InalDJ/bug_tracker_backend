package com.helpdesk.audit.service;

import com.helpdesk.audit.dto.SecurityEventDto;
import com.helpdesk.audit.entity.SecurityEvent;
import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.repository.SecurityEventRepository;
import com.helpdesk.common.util.TextRules;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Slf4j
@Service
public class SecurityEventService {

	private final SecurityEventRepository repository;
	private final Clock clock;
	private final ZoneId zone;

	public SecurityEventService(SecurityEventRepository repository, Clock clock,
			@Value("${app.timezone}") ZoneId zone) {
		this.repository = repository;
		this.clock = clock;
		this.zone = zone;
	}

	// Присоединяется к транзакции вызывающего; вне транзакции - своя
	@Transactional
	public void record(SecurityEventType type, String username, Long userId, String details) {
		HttpServletRequest request = currentRequest();
		SecurityEvent event = new SecurityEvent();
		event.setType(type);
		event.setUsername(truncate(TextRules.toSingleLine(username), 100));
		event.setUserId(userId);
		if (request != null) {
			event.setIp(truncate(request.getRemoteAddr(), 45));
			event.setMethod(truncate(request.getMethod(), 10));
			event.setPath(truncate(TextRules.toSingleLine(request.getRequestURI()), 255));
		}
		event.setDetails(truncate(TextRules.toSingleLine(details), 1000));
		event.setCreatedAt(clock.instant());
		repository.save(event);
		log(event);
	}

	// Блокировка держится до конца транзакции входа, поэтому без нее вызывать нельзя
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean tryLockLoginAttempts(String username) {
		return Boolean.TRUE.equals(repository.tryLockUsername(username));
	}

	@Transactional(readOnly = true)
	public List<Instant> loginFailuresSince(String username, Instant since) {
		return repository.findCreatedAtSince(SecurityEventType.LOGIN_FAILURE, username, since);
	}

	@Transactional(readOnly = true)
	public Page<SecurityEventDto> search(SecurityEventType type, LocalDate from, LocalDate to, String q,
			Pageable pageable) {
		Specification<SecurityEvent> specification = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (type != null) {
				predicates.add(cb.equal(root.get("type"), type));
			}
			if (from != null) {
				predicates.add(cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"),
						from.atStartOfDay(zone).toInstant()));
			}
			if (to != null) {
				predicates.add(cb.lessThan(root.<Instant>get("createdAt"),
						to.plusDays(1).atStartOfDay(zone).toInstant()));
			}
			if (q != null && !q.trim().isEmpty()) {
				String pattern = "%" + escape(q.trim().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(cb.like(cb.lower(root.get("username")), pattern, '\\'));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};
		return repository.findAll(specification, pageable).map(this::toDto);
	}

	private SecurityEventDto toDto(SecurityEvent e) {
		return new SecurityEventDto(e.getId(), e.getType(), e.getUsername(), e.getIp(), e.getMethod(), e.getPath(),
				e.getDetails(), e.getCreatedAt());
	}

	private void log(SecurityEvent e) {
		String message = "Событие безопасности {}: пользователь={}, ip={}, запрос={} {}, детали={}";
		Object[] args = {e.getType(), e.getUsername(), e.getIp(), e.getMethod(), e.getPath(), e.getDetails()};
		switch (e.getType()) {
			case LOGIN_SUCCESS, PASSWORD_CHANGED, PASSWORD_RESET, USER_CREATED, USER_UPDATED, SETTINGS_CHANGED ->
					log.info(message, args);
			default -> log.warn(message, args);
		}
	}

	private static HttpServletRequest currentRequest() {
		return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
				? attributes.getRequest()
				: null;
	}

	private static String truncate(String value, int max) {
		return value == null || value.length() <= max ? value : value.substring(0, max);
	}

	// Экранирование спецсимволов LIKE
	private static String escape(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}
}
