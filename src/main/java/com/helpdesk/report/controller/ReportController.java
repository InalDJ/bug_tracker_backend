package com.helpdesk.report.controller;

import com.helpdesk.report.dto.ReportComparisonDto;
import com.helpdesk.report.dto.ReportSummaryDto;
import com.helpdesk.report.service.ReportExportService;
import com.helpdesk.report.service.ReportFile;
import com.helpdesk.report.service.ReportQuery;
import com.helpdesk.report.service.ReportQueryParser;
import com.helpdesk.report.service.ReportService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
@SecurityRequirement(name = "bearerAuth")
public class ReportController {

	private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	private final ReportService reportService;
	private final ReportExportService exportService;

	public ReportController(ReportService reportService, ReportExportService exportService) {
		this.reportService = reportService;
		this.exportService = exportService;
	}

	@GetMapping("/summary")
	public ReportSummaryDto summary(
			@RequestParam(name = "start", required = false) String start,
			@RequestParam(name = "end", required = false) String end,
			@RequestParam(name = "granularity", required = false) String granularity) {
		return reportService.summary(ReportQueryParser.parseMain(start, end, granularity));
	}

	@GetMapping("/compare")
	public ReportComparisonDto compare(
			@RequestParam(name = "start", required = false) String start,
			@RequestParam(name = "end", required = false) String end,
			@RequestParam(name = "granularity", required = false) String granularity,
			@RequestParam(name = "compareStart", required = false) String compareStart,
			@RequestParam(name = "compareEnd", required = false) String compareEnd) {
		ReportQuery current = ReportQueryParser.parseMain(start, end, granularity);
		return reportService.compare(current,
				ReportQueryParser.parseCompare(compareStart, compareEnd, current.granularity()));
	}

	// без produces: ошибки должны уходить как application/problem+json
	@GetMapping("/export")
	public ResponseEntity<byte[]> export(
			@RequestParam(name = "start", required = false) String start,
			@RequestParam(name = "end", required = false) String end,
			@RequestParam(name = "granularity", required = false) String granularity) {
		ReportFile file = exportService.export(ReportQueryParser.parseMain(start, end, granularity));
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_TYPE, XLSX)
				.header(HttpHeaders.CONTENT_DISPOSITION,
						"attachment; filename=\"" + file.fileName() + "\"; filename*=UTF-8''" + file.fileName())
				.body(file.content());
	}
}
