package com.helpdesk;

import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Перед тестами схема очищается и накатывается заново - один раз на JVM тестов: повторная очистка
 * пересоздала бы enum-типы с новыми OID и сломала бы серверные подготовленные запросы в пулах
 * кэшированных контекстов. Данные между тестами очищает {@code truncateTables}.
 * Очистка разрешена только для базы, имя которой оканчивается на _test.
 */
@TestConfiguration
@Profile("test")
public class TestFlywayConfig {

	private static final AtomicBoolean CLEANED = new AtomicBoolean();

	@Bean
	public FlywayMigrationStrategy cleanMigrateStrategy() {
		return flyway -> {
			String database = new JdbcTemplate(flyway.getConfiguration().getDataSource())
					.queryForObject("SELECT current_database()", String.class);
			if (database == null || !database.endsWith("_test")) {
				throw new IllegalStateException(
						"Очистка схемы разрешена только для базы с суффиксом _test, текущая база: " + database);
			}
			if (CLEANED.compareAndSet(false, true)) {
				flyway.clean();
			}
			flyway.migrate();
		};
	}
}
