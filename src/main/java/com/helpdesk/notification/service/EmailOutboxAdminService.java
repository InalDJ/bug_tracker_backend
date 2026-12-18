package com.helpdesk.notification.service;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.notification.dto.EmailOutboxDto;
import com.helpdesk.notification.entity.EmailOutbox;
import com.helpdesk.notification.entity.EmailStatus;
import com.helpdesk.notification.repository.EmailOutboxRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Журнал писем и повторная отправка. */
@Service
public class EmailOutboxAdminService {

	private static final String RETRY = "UPDATE email_outbox SET status = 'PENDING', attempts = 0, next_attempt_at = ?"
			+ " WHERE id = ? AND status = 'FAILED'";

	private final EmailOutboxRepository repository;
	private final JdbcTemplate jdbc;
	private final SecurityEventService securityEventService;
	private final Clock clock;

	public EmailOutboxAdminService(EmailOutboxRepository repository, JdbcTemplate jdbc,
			SecurityEventService securityEventService, Clock clock) {
		this.repository = repository;
		this.jdbc = jdbc;
		this.securityEventService = securityEventService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Page<EmailOutboxDto> list(EmailStatus status, Pageable pageable) {
		Page<EmailOutbox> page = status == null ? repository.findAll(pageable)
				: repository.findByStatus(status, pageable);
		return page.map(e -> new EmailOutboxDto(e.getId(), e.getRecipientEmail(), e.getSubject(), e.getStatus(),
				e.getAttempts(), e.getLastError(), e.getCreatedAt(), e.getSentAt()));
	}

	@Transactional
	public void retry(AuthUser actor, Long id) {
		if (jdbc.update(RETRY, OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC), id) == 0) {
			if (!repository.existsById(id)) {
				throw Problems.notFound();
			}
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "EMAIL_NOT_FAILED",
					"Повторить можно только письмо со статусом «Ошибка».");
		}
		securityEventService.record(SecurityEventType.SETTINGS_CHANGED, actor.username(), actor.id(),
				"Повторная отправка письма " + id);
	}
}
