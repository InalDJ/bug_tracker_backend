package com.helpdesk.report.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.report.dto.ReportComparisonDto;
import com.helpdesk.report.dto.ReportGranularity;
import com.helpdesk.report.dto.ReportPeriodDto;
import com.helpdesk.report.dto.ReportRatingDto;
import com.helpdesk.report.dto.ReportSlaDto;
import com.helpdesk.report.dto.ReportSummaryDto;
import com.helpdesk.report.service.ReportExportService;
import com.helpdesk.report.service.ReportFile;
import com.helpdesk.report.service.ReportQuery;
import com.helpdesk.report.service.ReportService;
import com.helpdesk.support.TestUsers;
import com.helpdesk.support.WebSliceTestConfig;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = ReportController.class)
@Import(WebSliceTestConfig.class)
class ReportControllerTest {

	private static final String PERIOD = "start=2026-06-01&end=2026-06-30";
	private static final String SUMMARY = "/api/reports/summary?" + PERIOD;
	private static final String COMPARE = "/api/reports/compare?" + PERIOD
			+ "&compareStart=2026-05-01&compareEnd=2026-05-31";
	private static final String EXPORT = "/api/reports/export?" + PERIOD;
	private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
	private static final byte[] CONTENT = {1, 2, 3};

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtService jwtService;

	@MockitoBean
	private ReportService reportService;

	@MockitoBean
	private ReportExportService exportService;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private SecurityEventService securityEventService;

	@BeforeEach
	void stubServices() {
		ReportSummaryDto summary = new ReportSummaryDto(
				new ReportPeriodDto(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), ReportGranularity.DAY), 0,
				Map.of(), 0, null, null, new ReportSlaDto(0, 0, 0, null, 0), new ReportRatingDto(null, 0), List.of(),
				List.of(), List.of(), List.of());
		when(reportService.summary(any())).thenReturn(summary);
		when(reportService.compare(any(), any())).thenReturn(new ReportComparisonDto(summary, summary));
		when(exportService.export(any())).thenReturn(new ReportFile("report_20260601_20260630.xlsx", CONTENT));
	}

	@ParameterizedTest
	@ValueSource(strings = {SUMMARY, COMPARE, EXPORT})
	void anonymousIsUnauthorized(String url) throws Exception {
		mvc.perform(get(url)).andExpect(status().isUnauthorized());
	}

	@ParameterizedTest
	@EnumSource(value = UserRole.class, names = {"OPERATOR", "EXECUTOR", "REQUESTER"})
	void otherRolesAreForbidden(UserRole role) throws Exception {
		for (String url : List.of(SUMMARY, COMPARE, EXPORT)) {
			mvc.perform(authorized(get(url), role)).andExpect(status().isForbidden());
		}
	}

	@ParameterizedTest
	@EnumSource(value = UserRole.class, names = {"ANALYST", "ADMIN"})
	void reportRolesAreAllowed(UserRole role) throws Exception {
		for (String url : List.of(SUMMARY, COMPARE, EXPORT)) {
			mvc.perform(authorized(get(url), role)).andExpect(status().isOk());
		}
	}

	@Test
	void summaryKeepsNullsAndDates() throws Exception {
		mvc.perform(authorized(get(SUMMARY), UserRole.ANALYST))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.avgResolutionMinutes").value(nullValue()))
				.andExpect(jsonPath("$.byStatus.NEW").value(0))
				.andExpect(jsonPath("$.period.start").value("2026-06-01"));

		verify(reportService).summary(
				new ReportQuery(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), ReportGranularity.DAY));
	}

	@Test
	void missingDatesAreListedTogether() throws Exception {
		mvc.perform(authorized(get("/api/reports/summary"), UserRole.ANALYST))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[0].field").value("start"))
				.andExpect(jsonPath("$.errors[1].field").value("end"));
	}

	@Test
	void reversedPeriodPointsToEnd() throws Exception {
		mvc.perform(authorized(get("/api/reports/summary?start=2026-06-02&end=2026-06-01"), UserRole.ANALYST))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.errors[0].field").value("end"))
				.andExpect(jsonPath("$.errors[0].message").value("Дата окончания раньше даты начала"));
	}

	@Test
	void unknownGranularityIsRejected() throws Exception {
		mvc.perform(authorized(get(SUMMARY + "&granularity=day"), UserRole.ANALYST))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors[0].field").value("granularity"));
	}

	@Test
	void compareReportsMainPeriodErrorsFirst() throws Exception {
		String url = "/api/reports/compare?start=x&end=2026-06-30&compareStart=y&compareEnd=z";

		mvc.perform(authorized(get(url), UserRole.ANALYST))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.length()").value(1))
				.andExpect(jsonPath("$.errors[0].field").value("start"));
	}

	@Test
	void exportReturnsFile() throws Exception {
		mvc.perform(authorized(get(EXPORT), UserRole.ANALYST))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_TYPE, XLSX))
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
						"attachment; filename=\"report_20260601_20260630.xlsx\"; "
								+ "filename*=UTF-8''report_20260601_20260630.xlsx"))
				.andExpect(content().bytes(CONTENT));
	}

	@Test
	void exportErrorIsProblemJson() throws Exception {
		mvc.perform(authorized(get("/api/reports/export").header(HttpHeaders.ACCEPT, "*/*"), UserRole.ANALYST))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder, UserRole role) {
		var user = TestUsers.register(userRepository, role.ordinal() + 1, role, false);
		return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtService.issue(user).token());
	}
}
