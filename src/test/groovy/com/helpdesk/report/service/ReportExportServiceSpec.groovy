package com.helpdesk.report.service

import com.helpdesk.report.dto.ReportGranularity
import com.helpdesk.report.repository.ReportRepository
import java.time.LocalDate
import java.time.ZoneId
import org.springframework.transaction.PlatformTransactionManager
import spock.lang.Specification

class ReportExportServiceSpec extends Specification {

    def repository = Stub(ReportRepository) {
        findCohort(_, _) >> []
        findClosedAt(_, _) >> []
    }
    def service = new ReportExportService(new ReportService(repository, new ReportSummaryCache(),
            Stub(PlatformTransactionManager), ZoneId.of('Europe/Moscow')))

    def "имя файла и содержимое"() {
        when:
        def file = service.export(new ReportQuery(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30),
                ReportGranularity.DAY))

        then:
        file.fileName() == 'report_20260601_20260630.xlsx'
        file.content().length > 0
    }
}
