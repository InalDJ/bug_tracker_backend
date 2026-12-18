package com.helpdesk.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.ticket.dto.TicketCreateRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class RoutingConcurrencyIT extends TicketTestBase {

	private static final int REQUESTS = 20;

	private List<User> executors;

	@BeforeEach
	void createGroup() {
		executors = List.of(executor, user("second", UserRole.EXECUTOR), user("third", UserRole.EXECUTOR));
		Long groupId = group("Сеть");
		executors.forEach(member -> addToGroup(member, groupId));
		linkCategory(CATEGORY_ID, groupId);
	}

	@Test
	void parallelCreationsAreBalanced() throws Exception {
		createInParallel();

		List<Integer> counts = assignedCounts();
		assertThat(counts.stream().mapToInt(Integer::intValue).sum()).isEqualTo(REQUESTS);
		assertThat(Collections.max(counts) - Collections.min(counts)).isLessThanOrEqualTo(1);
	}

	@Test
	void parallelCreationsRespectThreshold() throws Exception {
		setMaxAssignments(5);

		createInParallel();

		assertThat(assignedCounts()).containsExactly(5, 5, 5);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ticket WHERE assignee_id IS NULL", Integer.class))
				.isEqualTo(5);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ticket_event WHERE type = 'ROUTING_FAILED'",
				Integer.class)).isEqualTo(5);
	}

	/** 20 одновременных созданий: все успешны, номера уникальны. */
	private void createInParallel() throws Exception {
		String token = bearer(requester);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(REQUESTS);
		try {
			List<Future<TicketDto>> futures = new ArrayList<>();
			for (int i = 0; i < REQUESTS; i++) {
				futures.add(pool.submit(() -> {
					start.await();
					return client.post().uri("/api/tickets")
							.header(HttpHeaders.AUTHORIZATION, token)
							.contentType(MediaType.APPLICATION_JSON)
							.body(new TicketCreateRequest("Нет сети", "Пропало соединение", CATEGORY_ID, null))
							.exchange().expectStatus().isCreated()
							.expectBody(TicketDto.class).returnResult().getResponseBody();
				}));
			}
			start.countDown();
			pool.shutdown();
			assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

			List<String> numbers = new ArrayList<>();
			for (Future<TicketDto> future : futures) {
				numbers.add(future.get().number());
			}
			assertThat(numbers).hasSize(REQUESTS).doesNotHaveDuplicates();
		} finally {
			pool.shutdownNow();
		}
	}

	private List<Integer> assignedCounts() {
		return executors.stream()
				.map(member -> jdbc.queryForObject("SELECT count(*) FROM ticket WHERE assignee_id = ?", Integer.class,
						member.getId()))
				.toList();
	}
}
