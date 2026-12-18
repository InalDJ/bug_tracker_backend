package com.helpdesk.report.service;

import com.helpdesk.report.dto.ReportComparisonDto;
import com.helpdesk.report.dto.ReportSummaryDto;
import com.helpdesk.report.repository.ReportRepository;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Отчеты: только чтение, один снимок REPEATABLE READ; кэш проверяется вне транзакции. */
@Service
public class ReportService {

	private static final int CACHE_OVER_DAYS = 31;

	private final ReportRepository repository;
	private final ReportSummaryCache cache;
	private final TransactionTemplate transaction;
	private final ZoneId zone;

	public ReportService(ReportRepository repository, ReportSummaryCache cache,
			PlatformTransactionManager transactionManager, @Value("${app.timezone}") ZoneId zone) {
		this.repository = repository;
		this.cache = cache;
		this.transaction = new TransactionTemplate(transactionManager);
		this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
		this.transaction.setReadOnly(true);
		this.zone = zone;
	}

	public ReportSummaryDto summary(ReportQuery query) {
		return query.days() > CACHE_OVER_DAYS ? cache.get(query, this::load) : load(query);
	}

	/** Обе сводки из одного снимка, без кэша. */
	public ReportComparisonDto compare(ReportQuery current, ReportQuery comparison) {
		return transaction.execute(status -> new ReportComparisonDto(aggregate(current), aggregate(comparison)));
	}

	private ReportSummaryDto load(ReportQuery query) {
		return transaction.execute(status -> aggregate(query));
	}

	private ReportSummaryDto aggregate(ReportQuery query) {
		return ReportAggregator.summarize(query, repository.findCohort(query.from(zone), query.to(zone)),
				repository.findClosedAt(query.from(zone), query.to(zone)), zone);
	}
}
