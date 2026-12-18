package com.helpdesk.report.service;

import org.springframework.stereotype.Service;

@Service
public class ReportExportService {

	private final ReportService reportService;

	public ReportExportService(ReportService reportService) {
		this.reportService = reportService;
	}

	public ReportFile export(ReportQuery query) {
		byte[] content = ReportWorkbookBuilder.build(reportService.summary(query));
		return new ReportFile(ReportWorkbookBuilder.fileName(query.start(), query.end()), content);
	}
}
