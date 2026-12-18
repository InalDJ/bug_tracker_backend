package com.helpdesk.report.service

import com.helpdesk.report.dto.ReportGranularity
import com.helpdesk.report.repository.ReportRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.SimpleTransactionStatus
import spock.lang.Specification

class ReportServiceSpec extends Specification {

    def repository = Mock(ReportRepository)
    def transactionManager = Mock(PlatformTransactionManager)
    def service = new ReportService(repository, new ReportSummaryCache(), transactionManager,
            ZoneId.of('Europe/Moscow'))

    private static ReportQuery query(String start, String end) {
        new ReportQuery(LocalDate.parse(start), LocalDate.parse(end), ReportGranularity.DAY)
    }

    def "сводка считается в транзакции REPEATABLE READ только для чтения"() {
        when:
        service.summary(query('2026-06-01', '2026-06-30'))

        then:
        1 * transactionManager.getTransaction({ TransactionDefinition d ->
            d.isolationLevel == TransactionDefinition.ISOLATION_REPEATABLE_READ && d.readOnly
        }) >> new SimpleTransactionStatus()
        1 * repository.findCohort(Instant.parse('2026-05-31T21:00:00Z'), Instant.parse('2026-06-30T21:00:00Z')) >> []
        1 * repository.findClosedAt(Instant.parse('2026-05-31T21:00:00Z'), Instant.parse('2026-06-30T21:00:00Z')) >> []
    }

    def "период длиннее 31 дня кэшируется"() {
        when:
        service.summary(query('2026-06-01', '2026-07-02'))
        service.summary(query('2026-06-01', '2026-07-02'))

        then:
        1 * repository.findCohort(_, _) >> []
        1 * repository.findClosedAt(_, _) >> []
    }

    def "период 31 день не кэшируется"() {
        when:
        service.summary(query('2026-07-01', '2026-07-31'))
        service.summary(query('2026-07-01', '2026-07-31'))

        then:
        2 * repository.findCohort(_, _) >> []
        2 * repository.findClosedAt(_, _) >> []
    }

    def "сравнение: одна транзакция, обе сводки, без кэша"() {
        given:
        def cache = Mock(ReportSummaryCache)
        def uncached = new ReportService(repository, cache, transactionManager, ZoneId.of('Europe/Moscow'))

        when:
        def result = uncached.compare(query('2026-01-01', '2026-03-31'), query('2025-01-01', '2025-03-31'))

        then:
        1 * transactionManager.getTransaction(_) >> new SimpleTransactionStatus()
        2 * repository.findCohort(_, _) >> []
        2 * repository.findClosedAt(_, _) >> []
        0 * cache._
        result.current().period().start() == LocalDate.of(2026, 1, 1)
        result.comparison().period().start() == LocalDate.of(2025, 1, 1)
    }
}
