package com.helpdesk.auth.service;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.common.exception.TooManyAttemptsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class LoginAttemptService {

	private static final int FAILURE_LIMIT = 5;
	private static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);

	private final SecurityEventService securityEventService;
	private final Clock clock;

	public LoginAttemptService(SecurityEventService securityEventService, Clock clock) {
		this.securityEventService = securityEventService;
		this.clock = clock;
	}

	// Без @Transactional: иначе исключение, пройдя через прокси этого сервиса, пометит транзакцию входа
	// rollback-only, и вместо ответа будет UnexpectedRollbackException
	public void checkNotLocked(String username) {
		// параллельная попытка того же логина; в журнал не пишется
		if (!securityEventService.tryLockLoginAttempts(username)) {
			throw new TooManyAttemptsException(1);
		}
		Instant now = clock.instant();
		// Список отсортирован по возрастанию времени
		List<Instant> failures = securityEventService.loginFailuresSince(username, now.minus(FAILURE_WINDOW));
		if (failures.size() < FAILURE_LIMIT) {
			return;
		}
		long millis = Duration.between(now, failures.get(0).plus(FAILURE_WINDOW)).toMillis();
		securityEventService.record(SecurityEventType.LOGIN_LOCKED, username, null,
				"Превышено число попыток входа");
		throw new TooManyAttemptsException(Math.max(1, Math.ceilDiv(millis, 1000L)));
	}
}
