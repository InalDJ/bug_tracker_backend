package com.helpdesk.report.service

import com.helpdesk.common.exception.ApiException
import com.helpdesk.report.dto.ReportGranularity
import java.time.LocalDate
import spock.lang.Specification

class ReportQueryParserSpec extends Specification {

    static final String BAD_DATE = 'Укажите дату в формате ГГГГ-ММ-ДД'

    private static List<List<String>> errors(ApiException e) {
        e.errors.collect { [it.field(), it.message()] }
    }

    def "корректный период разбирается"() {
        expect:
        ReportQueryParser.parseMain('2026-06-01', '2026-06-30', 'MONTH') ==
                new ReportQuery(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), ReportGranularity.MONTH)
    }

    def "неверная дата начала: #value"() {
        when:
        ReportQueryParser.parseMain(value, '2026-06-30', null)

        then:
        def e = thrown(ApiException)
        e.code == 'VALIDATION_FAILED'
        errors(e) == [['start', BAD_DATE]]

        where:
        value << [null, '', '2026-02-30', '2026-6-1', '01.06.2026', ' 2026-06-01', 'abc']
    }

    def "неверная дата окончания"() {
        when:
        ReportQueryParser.parseMain('2026-06-01', '2026-06-31', null)

        then:
        def e = thrown(ApiException)
        errors(e) == [['end', BAD_DATE]]
    }

    def "обе неверные даты перечисляются вместе: сначала start"() {
        when:
        ReportQueryParser.parseMain(null, 'x', 'bad')

        then:
        def e = thrown(ApiException)
        errors(e) == [['start', BAD_DATE], ['end', BAD_DATE]]
    }

    def "начало позже окончания"() {
        when:
        ReportQueryParser.parseMain('2026-06-02', '2026-06-01', 'bad')

        then:
        def e = thrown(ApiException)
        errors(e) == [['end', 'Дата окончания раньше даты начала']]
    }

    def "период 731 день допустим"() {
        expect:
        ReportQueryParser.parseMain('2026-01-01', '2028-01-01', null).days() == 731
    }

    def "период 732 дня недопустим"() {
        when:
        ReportQueryParser.parseMain('2026-01-01', '2028-01-02', null)

        then:
        def e = thrown(ApiException)
        errors(e) == [['end', 'Период не больше 731 дня']]
    }

    def "шаг по умолчанию до #end - #expected"() {
        expect:
        ReportQueryParser.parseMain('2026-01-01', end, null).granularity() == expected

        where:
        end          | expected
        '2026-01-01' | ReportGranularity.DAY
        '2026-03-03' | ReportGranularity.DAY
        '2026-03-04' | ReportGranularity.WEEK
    }

    def "недопустимый шаг: '#value'"() {
        when:
        ReportQueryParser.parseMain('2026-06-01', '2026-06-30', value)

        then:
        def e = thrown(ApiException)
        errors(e) == [['granularity', 'Недопустимый шаг']]

        where:
        value << ['', 'day', 'YEAR']
    }

    def "период сравнения наследует шаг основного"() {
        expect:
        ReportQueryParser.parseCompare('2026-05-01', '2026-05-31', ReportGranularity.MONTH) ==
                new ReportQuery(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), ReportGranularity.MONTH)
    }

    def "ошибки периода сравнения: #start - #end"() {
        when:
        ReportQueryParser.parseCompare(start, end, ReportGranularity.DAY)

        then:
        def e = thrown(ApiException)
        errors(e) == expected

        where:
        start        | end          | expected
        null         | ''           | [['compareStart', BAD_DATE], ['compareEnd', BAD_DATE]]
        '2026-05-02' | '2026-05-01' | [['compareEnd', 'Дата окончания раньше даты начала']]
        '2026-01-01' | '2028-01-02' | [['compareEnd', 'Период не больше 731 дня']]
    }
}
