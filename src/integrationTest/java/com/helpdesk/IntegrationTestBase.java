package com.helpdesk;

import com.helpdesk.auth.service.JwtService;
import com.helpdesk.report.service.ReportSummaryCache;
import com.helpdesk.sla.service.CalendarService;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureRestTestClient
@Import({TestFlywayConfig.class, MutableClockConfig.class})
public abstract class IntegrationTestBase {

	@Autowired
	protected RestTestClient client;

	@Autowired
	protected JdbcTemplate jdbc;

	@Autowired
	protected UserRepository userRepository;

	@Autowired
	protected PasswordEncoder passwordEncoder;

	@Autowired
	protected Clock clock;

	@Autowired
	protected MutableClock mutableClock;

	@Autowired
	protected JwtService jwtService;

	@Autowired
	private CalendarService calendarService;

	@Autowired
	private ReportSummaryCache reportSummaryCache;

	@Autowired
	@Qualifier("notificationExecutor")
	private ThreadPoolTaskExecutor notificationExecutor;

	/** Ждет, пока поток уведомлений выполнит все поставленные задачи. */
	protected void awaitNotifications() {
		ThreadPoolExecutor pool = notificationExecutor.getThreadPoolExecutor();
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (pool.getCompletedTaskCount() != pool.getTaskCount()) {
			if (System.nanoTime() > deadline) {
				throw new AssertionError("Уведомления не обработаны за 10 с");
			}
			try {
				Thread.sleep(20);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new AssertionError("Ожидание уведомлений прервано", e);
			}
		}
	}

	protected User createUser(String username, UserRole role, String password, boolean mustChange) {
		Instant now = clock.instant();
		User user = new User();
		user.setUsername(username);
		user.setPasswordHash(passwordEncoder.encode(password));
		user.setFullName(username);
		user.setEmail(username + "@helpdesk.local");
		user.setRole(role);
		user.setActive(true);
		user.setMustChangePassword(mustChange);
		user.setCreatedAt(now);
		user.setUpdatedAt(now);
		return userRepository.save(user);
	}

	protected String bearer(User user) {
		return "Bearer " + jwtService.issue(user).token();
	}

	protected int securityEvents(String type) {
		return jdbc.queryForObject("SELECT count(*) FROM security_event WHERE type = ?", Integer.class, type);
	}

	@AfterEach
	void resetClock() {
		awaitNotifications();
		mutableClock.reset();
	}

	@BeforeEach
	void truncateTables() {
		awaitNotifications();
		List<String> tables = jdbc.queryForList(
				"SELECT quote_ident(tablename) FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'",
				String.class);
		if (!tables.isEmpty()) {
			jdbc.execute("TRUNCATE TABLE " + String.join(", ", tables) + " RESTART IDENTITY CASCADE");
		}
		ResourceDatabasePopulator seeds = new ResourceDatabasePopulator(
				new ClassPathResource("db/migration/V10__seed_reference_data.sql"),
				new ClassPathResource("db/migration/V11__seed_categories.sql"));
		seeds.setSqlScriptEncoding("UTF-8");
		seeds.execute(jdbc.getDataSource());
		calendarService.invalidate();
		reportSummaryCache.clear();
	}
}
