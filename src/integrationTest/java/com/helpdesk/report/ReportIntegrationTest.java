package com.helpdesk.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.report.dto.AssigneeReportRowDto;
import com.helpdesk.report.dto.CategoryReportRowDto;
import com.helpdesk.report.dto.PriorityReportRowDto;
import com.helpdesk.report.dto.ReportComparisonDto;
import com.helpdesk.report.dto.ReportGranularity;
import com.helpdesk.report.dto.ReportPeriodDto;
import com.helpdesk.report.dto.ReportRatingDto;
import com.helpdesk.report.dto.ReportSlaDto;
import com.helpdesk.report.dto.ReportSummaryDto;
import com.helpdesk.report.dto.TimelinePointDto;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class ReportIntegrationTest extends IntegrationTestBase {

	private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
	private static final String JUNE = "start=2026-06-01&end=2026-06-30&granularity=WEEK";
	private static final String STATION = "Рабочая станция и периферия";
	private static final String NETWORK = "Сетевые инциденты и удаленный доступ";

	private User analyst;
	private User requester;
	private User anna;
	private User boris;
	private long stationId;
	private long networkId;
	private int sequence;

	@BeforeEach
	void createFixture() {
		sequence = 0;
		analyst = createUser("analyst", UserRole.ANALYST, "Password1", false);
		requester = createUser("requester", UserRole.REQUESTER, "Password1", false);
		anna = createUser("anna", UserRole.EXECUTOR, "Password1", false);
		boris = createUser("boris", UserRole.EXECUTOR, "Password1", false);
		stationId = categoryId(STATION);
		networkId = categoryId(NETWORK);
		long printersId = jdbc.queryForObject(
				"INSERT INTO category (name, parent_id) VALUES ('Принтеры', ?) RETURNING id", Long.class, stationId);

		// подкатегория сворачивается в корень
		insert(new Fixture(TicketStatus.CLOSED, TicketPriority.HIGH, printersId, boris.getId(),
				"2026-06-02T07:00:00Z", 10, 60, "2026-06-03T07:00:00Z", false, false, 5));
		insert(new Fixture(TicketStatus.CLOSED, TicketPriority.HIGH, stationId, boris.getId(),
				"2026-06-09T07:00:00Z", 20, 120, "2026-06-10T07:00:00Z", false, true, 4));
		// активная заявка с нарушениями
		insert(new Fixture(TicketStatus.IN_PROGRESS, TicketPriority.MEDIUM, networkId, anna.getId(),
				"2026-06-16T07:00:00Z", 30, null, null, true, true, null));
		// без категории и исполнителя; в Москве это уже 1 июня
		insert(open(TicketPriority.LOW, "2026-05-31T21:30:00Z"));
		// создана в мае, закрыта в июне
		insert(new Fixture(TicketStatus.CLOSED, TicketPriority.MEDIUM, networkId, anna.getId(),
				"2026-05-20T07:00:00Z", 40, 100, "2026-06-05T07:00:00Z", false, false, 3));
		// в Москве это уже 1 июля
		insert(open(TicketPriority.LOW, "2026-06-30T21:30:00Z"));
	}

	@Test
	void summaryHasExactValues() {
		ReportSummaryDto s = summary(JUNE);

		assertThat(s.period()).isEqualTo(period("2026-06-01", "2026-06-30"));
		assertThat(s.total()).isEqualTo(4);
		assertThat(s.byStatus().values()).containsExactly(1L, 1L, 0L, 0L, 2L, 0L);
		assertThat(s.closed()).isEqualTo(2);
		assertThat(s.avgResolutionMinutes()).isEqualTo(90.0);
		assertThat(s.avgFirstResponseMinutes()).isEqualTo(20.0);
		assertThat(s.sla()).isEqualTo(new ReportSlaDto(2, 1, 1, 50.0, 1));
		assertThat(s.rating()).isEqualTo(new ReportRatingDto(4.5, 2));
		assertThat(s.byCategory()).containsExactly(
				new CategoryReportRowDto(stationId, STATION, 2, 2, 90.0, 1, 15.0),
				new CategoryReportRowDto(null, "Без категории", 1, 0, null, 0, null),
				new CategoryReportRowDto(networkId, NETWORK, 1, 0, null, 1, 30.0));
		assertThat(s.byPriority()).containsExactly(
				new PriorityReportRowDto(TicketPriority.HIGH, 2, 2, 90.0, 1),
				new PriorityReportRowDto(TicketPriority.LOW, 1, 0, null, 0),
				new PriorityReportRowDto(TicketPriority.MEDIUM, 1, 0, null, 1));
		assertThat(s.byAssignee()).containsExactly(
				new AssigneeReportRowDto(boris.getId(), "boris", 2, 2, 90.0, 1),
				new AssigneeReportRowDto(anna.getId(), "anna", 1, 0, null, 1));
		assertThat(s.timeline()).containsExactly(
				point("2026-06-01", 2, 2),
				point("2026-06-08", 1, 1),
				point("2026-06-15", 1, 0),
				point("2026-06-22", 0, 0),
				point("2026-06-29", 0, 0));
	}

	@Test
	void compareReturnsBothSummariesWithMainGranularity() {
		ReportComparisonDto result = client.get()
				.uri("/api/reports/compare?" + JUNE + "&compareStart=2026-05-01&compareEnd=2026-05-31")
				.header(HttpHeaders.AUTHORIZATION, bearer(analyst))
				.exchange()
				.expectStatus().isOk()
				.expectBody(ReportComparisonDto.class)
				.returnResult().getResponseBody();

		assertThat(result.current()).isEqualTo(summary(JUNE));
		ReportSummaryDto may = result.comparison();
		assertThat(may.period()).isEqualTo(period("2026-05-01", "2026-05-31"));
		assertThat(may.total()).isEqualTo(1);
		assertThat(may.byStatus().values()).containsExactly(0L, 0L, 0L, 0L, 1L, 0L);
		assertThat(may.closed()).isEqualTo(1);
		assertThat(may.avgResolutionMinutes()).isEqualTo(100.0);
		assertThat(may.avgFirstResponseMinutes()).isEqualTo(40.0);
		assertThat(may.sla()).isEqualTo(new ReportSlaDto(1, 1, 0, 100.0, 0));
		assertThat(may.rating()).isEqualTo(new ReportRatingDto(3.0, 1));
		assertThat(may.byCategory())
				.containsExactly(new CategoryReportRowDto(networkId, NETWORK, 1, 1, 100.0, 0, 40.0));
		assertThat(may.byPriority())
				.containsExactly(new PriorityReportRowDto(TicketPriority.MEDIUM, 1, 1, 100.0, 0));
		assertThat(may.byAssignee())
				.containsExactly(new AssigneeReportRowDto(anna.getId(), "anna", 1, 1, 100.0, 0));
		assertThat(may.timeline()).containsExactly(
				point("2026-04-27", 0, 0),
				point("2026-05-04", 0, 0),
				point("2026-05-11", 0, 0),
				point("2026-05-18", 1, 0),
				point("2026-05-25", 0, 0));
	}

	@Test
	void exportReturnsWorkbook() throws IOException {
		byte[] body = client.get()
				.uri("/api/reports/export?" + JUNE)
				.header(HttpHeaders.AUTHORIZATION, bearer(analyst))
				.exchange()
				.expectStatus().isOk()
				.expectHeader().valueEquals(HttpHeaders.CONTENT_TYPE, XLSX)
				.expectHeader().valueEquals(HttpHeaders.CONTENT_DISPOSITION,
						"attachment; filename=\"report_20260601_20260630.xlsx\"; "
								+ "filename*=UTF-8''report_20260601_20260630.xlsx")
				.expectBody(byte[].class)
				.returnResult().getResponseBody();

		try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(body))) {
			assertThat(workbook.getNumberOfSheets()).isEqualTo(5);
			List<String> names = List.of("Сводка", "По категориям", "Динамика", "По приоритетам", "По исполнителям");
			List<String> firstHeaders = List.of("Показатель", "Категория", "Дата", "Приоритет", "Исполнитель");
			for (int i = 0; i < names.size(); i++) {
				assertThat(workbook.getSheetName(i)).isEqualTo(names.get(i));
				assertThat(workbook.getSheetAt(i).getRow(0).getCell(0).getStringCellValue())
						.isEqualTo(firstHeaders.get(i));
			}
		}
	}

	@Test
	void onlyLongPeriodsAreCached() {
		String longPeriod = "start=2026-06-01&end=2026-07-10";
		String shortPeriod = "start=2026-06-01&end=2026-06-10";
		assertThat(summary(longPeriod).total()).isEqualTo(5);
		assertThat(summary(shortPeriod).total()).isEqualTo(3);

		insert(open(TicketPriority.LOW, "2026-06-04T07:00:00Z"));

		assertThat(summary(longPeriod).total()).isEqualTo(5);
		assertThat(summary(shortPeriod).total()).isEqualTo(4);
	}

	@Test
	void operatorIsForbidden() {
		User operator = createUser("operator", UserRole.OPERATOR, "Password1", false);

		client.get()
				.uri("/api/reports/summary?" + JUNE)
				.header(HttpHeaders.AUTHORIZATION, bearer(operator))
				.exchange()
				.expectStatus().isForbidden();
	}

	@Test
	void reversedPeriodIsRejected() {
		client.get()
				.uri("/api/reports/summary?start=2026-06-02&end=2026-06-01")
				.header(HttpHeaders.AUTHORIZATION, bearer(analyst))
				.exchange()
				.expectStatus().isBadRequest()
				.expectBody()
				.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
				.jsonPath("$.errors[0].field").isEqualTo("end");
	}

	private ReportSummaryDto summary(String query) {
		return client.get()
				.uri("/api/reports/summary?" + query)
				.header(HttpHeaders.AUTHORIZATION, bearer(analyst))
				.exchange()
				.expectStatus().isOk()
				.expectBody(ReportSummaryDto.class)
				.returnResult().getResponseBody();
	}

	private static ReportPeriodDto period(String start, String end) {
		return new ReportPeriodDto(LocalDate.parse(start), LocalDate.parse(end), ReportGranularity.WEEK);
	}

	private static TimelinePointDto point(String bucketStart, long created, long closed) {
		return new TimelinePointDto(LocalDate.parse(bucketStart), created, closed);
	}

	private long categoryId(String name) {
		return jdbc.queryForObject("SELECT id FROM category WHERE name = ?", Long.class, name);
	}

	private record Fixture(TicketStatus status, TicketPriority priority, Long categoryId, Long assigneeId,
			String createdAt, Integer responseMinutes, Integer resolutionMinutes, String closedAt,
			boolean responseBreached, boolean resolutionBreached, Integer rating) {
	}

	private static Fixture open(TicketPriority priority, String createdAt) {
		return new Fixture(TicketStatus.NEW, priority, null, null, createdAt, null, null, null, false, false, null);
	}

	private void insert(Fixture f) {
		Instant created = Instant.parse(f.createdAt());
		OffsetDateTime due = utc(created.plus(Duration.ofDays(1)));
		sequence++;
		jdbc.update("""
				INSERT INTO ticket (number, title, description, status, priority, requester_id, assignee_id,
				    category_id, created_at, updated_at, first_response_at, resolved_at, closed_at,
				    response_due_at, response_warning_at, resolution_due_at, resolution_warning_at,
				    response_breached_at, resolution_breached_at, rating)
				VALUES (?, ?, ?, CAST(? AS ticket_status), CAST(? AS ticket_priority), ?, ?,
				    ?, ?, ?, ?, ?, ?,
				    ?, ?, ?, ?,
				    ?, ?, ?)
				""",
				"R-" + sequence, "Заявка отчета", "Описание", f.status().name(), f.priority().name(),
				requester.getId(), f.assigneeId(), f.categoryId(), utc(created), utc(created),
				after(created, f.responseMinutes()), after(created, f.resolutionMinutes()),
				f.closedAt() == null ? null : utc(Instant.parse(f.closedAt())),
				due, due, due, due,
				f.responseBreached() ? due : null, f.resolutionBreached() ? due : null, f.rating());
	}

	private static OffsetDateTime after(Instant created, Integer minutes) {
		return minutes == null ? null : utc(created.plus(Duration.ofMinutes(minutes)));
	}

	private static OffsetDateTime utc(Instant instant) {
		return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
	}
}
