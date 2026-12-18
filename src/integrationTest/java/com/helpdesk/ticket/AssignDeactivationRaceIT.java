package com.helpdesk.ticket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.ticket.dto.AssignRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.service.TicketActionService;
import com.helpdesk.user.dto.UserUpdateRequest;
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

class AssignDeactivationRaceIT extends TicketTestBase {

	@Autowired
	private UserAdminService userAdminService;

	@Autowired
	private TicketActionService ticketActionService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void assignWaitsForDeactivation() throws Exception {
		TicketDto created = createTicket(requester);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		Throwable failure;
		try {
			Future<?> deactivating = pool.submit(() -> transaction.executeWithoutResult(status -> {
				userAdminService.update(AuthUser.from(admin), executor.getId(), new UserUpdateRequest(
						executor.getFullName(), executor.getEmail(), UserRole.EXECUTOR, List.of(), false));
				locked.countDown();
				await(release);
			}));
			await(locked);
			Future<Throwable> assigning = pool.submit(() -> catchThrowable(() -> ticketActionService
					.assign(AuthUser.from(operator), created.id(),
							new AssignRequest(executor.getId(), null, created.version()))));
			awaitLockWait();
			release.countDown();
			deactivating.get(10, TimeUnit.SECONDS);
			failure = assigning.get(10, TimeUnit.SECONDS);
		} finally {
			release.countDown();
			pool.shutdownNow();
		}

		assertThat(failure).isInstanceOfSatisfying(ApiException.class,
				e -> assertThat(e.getCode()).isEqualTo("INVALID_ASSIGNEE"));
		assertThat(jdbc.queryForObject("SELECT assignee_id FROM ticket WHERE id = ?", Long.class, created.id()))
				.isNull();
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
