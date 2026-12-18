package com.helpdesk.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.auth.dto.ChangePasswordRequest;
import com.helpdesk.auth.dto.LoginRequest;
import com.helpdesk.auth.dto.LoginResponse;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

class AuthIT extends IntegrationTestBase {

	private static final String PASSWORD = "Secret2026";

	@Value("${security.jwt.secret}")
	private String secret;

	@Autowired
	private DataSource dataSource;

	@Test
	void successfulLogin() {
		User user = createUser("ivanov", UserRole.REQUESTER, PASSWORD, false);

		LoginResponse response = login("IVANOV", PASSWORD).expectStatus().isOk()
				.expectBody(LoginResponse.class).returnResult().getResponseBody();

		assertThat(response.tokenType()).isEqualTo("Bearer");
		assertThat(response.accessToken()).isNotBlank();
		assertThat(response.expiresAt()).isAfter(clock.instant());
		assertThat(response.user().username()).isEqualTo("ivanov");
		assertThat(userRepository.findById(user.getId()).orElseThrow().getLastLoginAt()).isNotNull();
		assertThat(securityEvents("LOGIN_SUCCESS")).isEqualTo(1);
	}

	@Test
	void loginRecordsForwardedClientIp() {
		createUser("ivanov", UserRole.REQUESTER, PASSWORD, false);

		client.post().uri("/api/auth/login")
				.header("X-Forwarded-For", "203.0.113.7")
				.contentType(MediaType.APPLICATION_JSON)
				.body(new LoginRequest("ivanov", PASSWORD))
				.exchange().expectStatus().isOk();

		assertThat(jdbc.queryForObject("SELECT ip FROM security_event WHERE type = 'LOGIN_SUCCESS'", String.class))
				.isEqualTo("203.0.113.7");
	}

	@Test
	void wrongPasswordAndInactiveUser() {
		createUser("ivanov", UserRole.REQUESTER, PASSWORD, false);
		User inactive = createUser("petrov", UserRole.REQUESTER, PASSWORD, false);
		inactive.setActive(false);
		userRepository.save(inactive);

		login("ivanov", "Wrong2026").expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.code").isEqualTo("INVALID_CREDENTIALS");
		login("petrov", PASSWORD).expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.code").isEqualTo("INVALID_CREDENTIALS");

		assertThat(securityEvents("LOGIN_FAILURE")).isEqualTo(2);
	}

	@Test
	void expiredToken() {
		User user = createUser("ivanov", UserRole.REQUESTER, PASSWORD, false);
		JwtService past = new JwtService(secret, 1000, Clock.offset(Clock.systemUTC(), Duration.ofDays(-1)));

		me("Bearer " + past.issue(user).token()).expectStatus().isUnauthorized()
				.expectBody().jsonPath("$.code").isEqualTo("TOKEN_EXPIRED");

		assertThat(securityEvents("TOKEN_REJECTED")).isEqualTo(1);
	}

	@Test
	void tokenVersionRevokesToken() {
		User user = createUser("ivanov", UserRole.REQUESTER, PASSWORD, false);
		String token = bearer(user);
		me(token).expectStatus().isOk();

		user.setTokenVersion(1);
		userRepository.save(user);

		me(token).expectStatus().isUnauthorized();
	}

	@Test
	void fiveFailuresLockLogin() {
		createUser("ivanov", UserRole.REQUESTER, PASSWORD, false);
		for (int i = 0; i < 5; i++) {
			login("ivanov", "Wrong2026").expectStatus().isUnauthorized();
		}

		login("ivanov", PASSWORD).expectStatus().isEqualTo(429)
				.expectHeader().exists(HttpHeaders.RETRY_AFTER);

		assertThat(securityEvents("LOGIN_LOCKED")).isEqualTo(1);
	}

	@Test
	void parallelAttemptsCannotExceedLimit() throws Exception {
		createUser("ivanov", UserRole.REQUESTER, PASSWORD, false);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(10);
		List<Integer> statuses = new ArrayList<>();
		try {
			List<Future<Integer>> attempts = new ArrayList<>();
			for (int i = 0; i < 10; i++) {
				attempts.add(pool.submit(() -> {
					start.await();
					return login("ivanov", "Wrong2026").expectBody().returnResult().getStatus().value();
				}));
			}
			start.countDown();
			for (Future<Integer> attempt : attempts) {
				statuses.add(attempt.get(30, TimeUnit.SECONDS));
			}
		} finally {
			pool.shutdownNow();
		}

		assertThat(statuses).isSubsetOf(401, 429);
		int unauthorized = Collections.frequency(statuses, 401);
		assertThat(unauthorized).isBetween(1, 5);
		assertThat(securityEvents("LOGIN_FAILURE")).isEqualTo(unauthorized);
	}

	@Test
	void loginWaitsNotWhileAnotherAttemptRuns() throws Exception {
		createUser("ivanov", UserRole.REQUESTER, PASSWORD, false);

		try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
			statement.execute("SELECT pg_advisory_lock(hashtext(lower('ivanov')))");
			try {
				login("ivanov", "Wrong2026").expectStatus().isEqualTo(429)
						.expectHeader().valueEquals(HttpHeaders.RETRY_AFTER, "1");
				assertThat(securityEvents("LOGIN_FAILURE")).isZero();
			} finally {
				statement.execute("SELECT pg_advisory_unlock(hashtext(lower('ivanov')))");
			}
		}

		login("ivanov", "Wrong2026").expectStatus().isUnauthorized();
	}

	@Test
	void zeroByteInUsernameIsBadRequest() {
		login("a\u0000b", PASSWORD).expectStatus().isBadRequest()
				.expectBody().jsonPath("$.code").isEqualTo("MALFORMED_REQUEST");
	}

	@Test
	void passwordChangeFlow() {
		User user = createUser("ivanov", UserRole.REQUESTER, PASSWORD, true);
		String oldToken = bearer(user);
		client.get().uri("/api/tickets").header(HttpHeaders.AUTHORIZATION, oldToken).exchange()
				.expectStatus().isForbidden()
				.expectBody().jsonPath("$.code").isEqualTo("PASSWORD_CHANGE_REQUIRED");

		LoginResponse response = client.post().uri("/api/auth/change-password")
				.header(HttpHeaders.AUTHORIZATION, oldToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(new ChangePasswordRequest(PASSWORD, "Another2026"))
				.exchange().expectStatus().isOk()
				.expectBody(LoginResponse.class).returnResult().getResponseBody();

		assertThat(response.user().mustChangePassword()).isFalse();
		me("Bearer " + response.accessToken()).expectStatus().isOk();
		me(oldToken).expectStatus().isUnauthorized();
		assertThat(securityEvents("PASSWORD_CHANGED")).isEqualTo(1);
	}

	private RestTestClient.ResponseSpec login(String username, String password) {
		return client.post().uri("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.body(new LoginRequest(username, password))
				.exchange();
	}

	private RestTestClient.ResponseSpec me(String token) {
		return client.get().uri("/api/auth/me").header(HttpHeaders.AUTHORIZATION, token).exchange();
	}
}
