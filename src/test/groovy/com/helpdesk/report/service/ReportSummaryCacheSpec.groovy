package com.helpdesk.report.service

import com.github.benmanes.caffeine.cache.Ticker
import com.helpdesk.report.dto.ReportGranularity
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Function
import spock.lang.Specification

class ReportSummaryCacheSpec extends Specification {

    def nanos = new AtomicLong()
    def cache = new ReportSummaryCache({ nanos.get() } as Ticker)
    def calls = new AtomicInteger()
    def key = new ReportQuery(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 1), ReportGranularity.DAY)
    Function loader = { ReportQuery q ->
        calls.incrementAndGet()
        ReportAggregator.summarize(q, [], [], ZoneId.of('Europe/Moscow'))
    } as Function

    def "значение живет один час после записи"() {
        when:
        cache.get(key, loader)
        nanos.set(Duration.ofMinutes(59).toNanos())
        cache.get(key, loader)

        then:
        calls.get() == 1

        when:
        nanos.set(Duration.ofMinutes(61).toNanos())
        cache.get(key, loader)

        then:
        calls.get() == 2
    }

    def "clear сбрасывает кэш"() {
        when:
        cache.get(key, loader)
        cache.clear()
        cache.get(key, loader)

        then:
        calls.get() == 2
    }

    def "исключение загрузчика пробрасывается и не кэшируется"() {
        when:
        cache.get(key, { throw new IllegalStateException('сбой') } as Function)

        then:
        thrown(IllegalStateException)

        when:
        cache.get(key, loader)

        then:
        calls.get() == 1
    }
}
