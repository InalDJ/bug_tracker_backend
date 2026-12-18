package com.helpdesk.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.auth.dto.ChangePasswordRequest;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.auth.service.AuthService;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.user.dto.UserUpdateRequest;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.service.UserAdminService;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class UserConcurrencyIT extends IntegrationTestBase {

	private static final String PASSWORD = "Secret2026";

	@Autowired
	private UserAdminService userAdminService;

	@Autowired
	private AuthService authService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void loginDoesNotRevertDeactivation() throws Exception {
		User boss = createUser("boss", UserRole.ADMIN, PASSWORD, false);
		User victim = createUser("victim", UserRole.EXECUTOR, PASSWORD, false);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		CountDownLatch loaded = new CountDownLatch(1);
		CountDownLatch deactivated = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Future<?> login = pool.submit(() -> transaction.executeWithoutResult(status -> {
				User user = userRepository.findByUsernameIgnoreCase("victim").orElseThrow();
				loaded.countDown();
				await(deactivated);
				user.setLastLoginAt(clock.instant());
			}));
			await(loaded);
			userAdminService.update(new AuthUser(boss.getId(), "boss", UserRole.ADMIN, false), victim.getId(),
					new UserUpdateRequest(victim.getFullName(), victim.getEmail(), UserRole.EXECUTOR, List.of(), false));
			deactivated.countDown();
			login.get(10, TimeUnit.SECONDS);
		} finally {
			deactivated.countDown();
			pool.shutdownNow();
		}

		assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND is_active = false"
				+ " AND token_version = 1 AND last_login_at IS NOT NULL", Integer.class, victim.getId())).isEqualTo(1);
	}

	@Test
	void changePasswordWaitsForReset() throws Exception {
		User boss = createUser("boss", UserRole.ADMIN, PASSWORD, false);
		User victim = createUser("victim", UserRole.REQUESTER, PASSWORD, false);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		CountDownLatch reset = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		Throwable failure;
		try {
			Future<?> resetting = pool.submit(() -> transaction.executeWithoutResult(status -> {
				userAdminService.resetPassword(AuthUser.from(boss), victim.getId());
				reset.countDown();
				await(release);
			}));
			await(reset);
			Future<Throwable> changing = pool.submit(() -> catchThrowable(() -> authService
					.changePassword(AuthUser.from(victim), new ChangePasswordRequest(PASSWORD, "Another2026"))));
			awaitLockWait();
			release.countDown();
			resetting.get(10, TimeUnit.SECONDS);
			failure = changing.get(10, TimeUnit.SECONDS);
		} finally {
			release.countDown();
			pool.shutdownNow();
		}

		assertThat(failure).isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getCode()).isEqualTo("INVALID_CURRENT_PASSWORD"));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND token_version = 1"
				+ " AND must_change_password = true", Integer.class, victim.getId())).isEqualTo(1);
	}

	/** Ждет, пока какая-либо транзакция в базе встанет в очередь за блокировкой. */
	private void awaitLockWait() throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity"
				+ " WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class) < 1) {
			if (System.nanoTime() > deadline) {
				throw new AssertionError("Ожидание блокировки не наступило за 5 с");
			}
			Thread.sleep(20);
		}
	}

	private static void await(CountDownLatch latch) {
		try {
			if (!latch.await(10, TimeUnit.SECONDS)) {
				throw new AssertionError("Сигнал не получен за 10 с");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError("Ожидание прервано", e);
		}
	}
}
