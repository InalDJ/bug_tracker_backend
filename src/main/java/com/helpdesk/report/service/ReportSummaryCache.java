package com.helpdesk.report.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.helpdesk.report.dto.ReportSummaryDto;
import java.time.Duration;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Кэш сводок: TTL 1 ч, без инвалидации. */
@Component
public class ReportSummaryCache {

	private final Cache<ReportQuery, ReportSummaryDto> cache;

	@Autowired
	public ReportSummaryCache() {
		this(Ticker.systemTicker());
	}

	ReportSummaryCache(Ticker ticker) {
		this.cache = Caffeine.newBuilder()
				.expireAfterWrite(Duration.ofHours(1))
				.maximumSize(100)
				.ticker(ticker)
				.build();
	}

	public ReportSummaryDto get(ReportQuery key, Function<ReportQuery, ReportSummaryDto> loader) {
		ReportSummaryDto cached = cache.getIfPresent(key);
		if (cached != null) {
			return cached;
		}
		// загрузчик вне compute-блокировки Caffeine; редкая повторная загрузка допустима
		ReportSummaryDto loaded = loader.apply(key);
		cache.put(key, loaded);
		return loaded;
	}

	public void clear() {
		cache.invalidateAll();
	}
}
