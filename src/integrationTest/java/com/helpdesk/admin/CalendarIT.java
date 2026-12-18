package com.helpdesk.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.sla.dto.CalendarExceptionDto;
import com.helpdesk.sla.dto.WorkDayDto;
import com.helpdesk.sla.dto.WorkScheduleDto;
import com.helpdesk.sla.service.WorkingTimeCalculator;
import com.helpdesk.user.entity.UserRole;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

class CalendarIT extends IntegrationTestBase {

	private static final String PASSWORD = "Secret2026";
	private static final String SCHEDULE = "/api/admin/calendar/schedule";
	private static final String EXCEPTIONS = "/api/admin/calendar/exceptions";
	private static final LocalDate MONDAY = LocalDate.of(2026, 6, 8);

	@Autowired
	private WorkingTimeCalculator calculator;

	private String adminToken;

	@BeforeEach
	void createAdmin() {
		adminToken = bearer(createUser("boss", UserRole.ADMIN, PASSWORD, false));
	}

	@Test
	void schedule() {
		get(SCHEDULE, adminToken).expectStatus().isOk()
				.expectBody()
				.jsonPath("$.days.length()").isEqualTo(7)
				.jsonPath("$.days[0].startTime").isEqualTo("09:00")
				.jsonPath("$.days[0].breakStart").isEqualTo("13:00")
				.jsonPath("$.days[5].working").isEqualTo(false);
	}

	@Test
	void scheduleWithoutWorkingDays() {
		WorkScheduleDto dto = new WorkScheduleDto(IntStream.rangeClosed(1, 7)
				.mapToObj(day -> new WorkDayDto(day, false, null, null, null, null))
				.toList());

		put(SCHEDULE, dto).expectStatus().isEqualTo(422)
				.expectBody().jsonPath("$.errors[0].field").isEqualTo("days");
	}

	@Test
	void exceptionLifecycle() {
		put(EXCEPTIONS + "/2026-06-08", dayOff(MONDAY)).expectStatus().isOk();
		get(EXCEPTIONS + "?year=2026", adminToken).expectStatus().isOk()
				.expectBody().jsonPath("$[0].date").isEqualTo("2026-06-08");
		get(EXCEPTIONS + "?year=26", adminToken).expectStatus().isBadRequest()
				.expectBody().jsonPath("$.code").isEqualTo("MALFORMED_REQUEST");
		put(EXCEPTIONS + "/2026-06-08", dayOff(MONDAY.plusDays(1))).expectStatus().isBadRequest()
				.expectBody().jsonPath("$.errors[0].field").isEqualTo("date");

		delete(EXCEPTIONS + "/2026-06-08").expectStatus().isNoContent();
		delete(EXCEPTIONS + "/2026-06-08").expectStatus().isNotFound();
	}

	@Test
	void changeResetsCache() {
		Instant friday = moscow("2026-06-05T17:00:00+03:00");
		assertThat(calculator.addWorkingMinutes(friday, 120)).isEqualTo(moscow("2026-06-08T10:00:00+03:00"));

		put(EXCEPTIONS + "/2026-06-08", dayOff(MONDAY)).expectStatus().isOk();

		assertThat(calculator.addWorkingMinutes(friday, 120)).isEqualTo(moscow("2026-06-09T10:00:00+03:00"));
	}

	@Test
	void accessIsRestricted() {
		get(SCHEDULE, bearer(createUser("oper", UserRole.OPERATOR, PASSWORD, false)))
				.expectStatus().isForbidden();
	}

	private static CalendarExceptionDto dayOff(LocalDate date) {
		return new CalendarExceptionDto(date, false, null, null, null, null, null);
	}

	private static Instant moscow(String value) {
		return OffsetDateTime.parse(value).toInstant();
	}

	private RestTestClient.ResponseSpec get(String uri, String token) {
		return client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private RestTestClient.ResponseSpec put(String uri, Object body) {
		return client.put().uri(uri)
				.header(HttpHeaders.AUTHORIZATION, adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.body(body)
				.exchange();
	}

	private RestTestClient.ResponseSpec delete(String uri) {
		return client.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, adminToken).exchange();
	}
}
