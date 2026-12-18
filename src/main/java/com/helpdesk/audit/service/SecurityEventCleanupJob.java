package com.helpdesk.audit.service;

import com.helpdesk.audit.repository.SecurityEventRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Ежедневно удаляет события безопасности старше срока хранения. */
@Slf4j
@Component
public class SecurityEventCleanupJob {

	private static final int RETENTION_DAYS = 365;

	private final SecurityEventRepository repository;
	private final Clock clock;

	public SecurityEventCleanupJob(SecurityEventRepository repository, Clock clock) {
		this.repository = repository;
		this.clock = clock;
	}

	@Scheduled(cron = "0 30 3 * * *", zone = "${app.timezone}")
	@Transactional
	public void purge() {
		int deleted = repository.deleteOlderThan(clock.instant().minus(RETENTION_DAYS, ChronoUnit.DAYS));
		log.info("Удалено старых событий безопасности: {}", deleted);
	}
}
