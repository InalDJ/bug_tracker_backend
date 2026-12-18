package com.helpdesk.sla.service

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import spock.lang.Specification

class WorkingTimeCalculatorSpec extends Specification {

    static final ZoneId ZONE = ZoneId.of('Europe/Moscow')

    static final List<WorkInterval> WEEKDAY = [interval('09:00', '13:00'), interval('14:00', '18:00')]

    static final Map<LocalDate, List<WorkInterval>> HOLIDAY = [(LocalDate.parse('2026-06-12')): []]

    static final Map<LocalDate, List<WorkInterval>> WORKING_SATURDAY =
            [(LocalDate.parse('2026-06-06')): [interval('10:00', '15:00')]]

    // 2026-06-08 - понедельник
    def "#start + #minutes мин = #expected"() {
        given:
        def calculator = new WorkingTimeCalculator(calendar(exceptions), ZONE)

        expect:
        calculator.addWorkingMinutes(moscow(start), minutes) == moscow(expected)

        where:
        start                 | minutes | exceptions       || expected
        '2026-06-08T08:00'    | 60      | [:]              || '2026-06-08T10:00'
        '2026-06-08T09:00'    | 240     | [:]              || '2026-06-08T13:00'
        '2026-06-08T12:30'    | 60      | [:]              || '2026-06-08T14:30'
        '2026-06-08T13:30'    | 30      | [:]              || '2026-06-08T14:30'
        '2026-06-08T09:00'    | 480     | [:]              || '2026-06-08T18:00'
        '2026-06-08T09:00'    | 481     | [:]              || '2026-06-09T09:01'
        '2026-06-08T18:00'    | 1       | [:]              || '2026-06-09T09:01'
        '2026-06-05T17:00'    | 120     | [:]              || '2026-06-08T10:00'
        '2026-06-06T12:00'    | 30      | [:]              || '2026-06-08T09:30'
        '2026-06-08T09:00:30' | 1       | [:]              || '2026-06-08T09:01:30'
        '2026-06-08T09:00'    | 1440    | [:]              || '2026-06-10T18:00'
        '2026-06-08T09:00'    | 2400    | [:]              || '2026-06-12T18:00'
        '2026-06-11T17:00'    | 120     | HOLIDAY          || '2026-06-15T10:00'
        '2026-06-05T17:00'    | 120     | WORKING_SATURDAY || '2026-06-06T11:00'
    }

    def "календарь без рабочего времени"() {
        given:
        def empty = { LocalDate date -> [] } as WorkingCalendar

        when:
        new WorkingTimeCalculator(empty, ZONE).addWorkingMinutes(moscow('2026-06-08T09:00'), 1)

        then:
        thrown(IllegalStateException)
    }

    def "срок за горизонтом ограничивается концом горизонта"() {
        given:
        def start = moscow('2026-06-08T09:00')

        expect:
        new WorkingTimeCalculator(calendar([:]), ZONE).addWorkingMinutes(start, 5_256_000) ==
                start.atZone(ZONE).toLocalDate().plusDays(3660).atStartOfDay(ZONE).toInstant()
    }

    def "неположительное число минут"() {
        when:
        new WorkingTimeCalculator(calendar([:]), ZONE).addWorkingMinutes(moscow('2026-06-08T09:00'), 0)

        then:
        thrown(IllegalArgumentException)
    }

    // 2026-06-05 - пятница
    def "#start + #days раб. дн. = #expected"() {
        given:
        def calculator = new WorkingTimeCalculator(calendar(exceptions), ZONE)

        expect:
        calculator.addWorkingDays(moscow(start), days) == moscow(expected)

        where:
        start              | days | exceptions                           || expected
        '2026-06-05T15:00' | 3    | [:]                                  || '2026-06-10T15:00'
        '2026-06-05T15:00' | 1    | [:]                                  || '2026-06-08T15:00'
        '2026-06-06T10:00' | 3    | [:]                                  || '2026-06-11T09:00'
        '2026-06-05T19:00' | 3    | [:]                                  || '2026-06-11T09:00'
        '2026-06-08T13:30' | 1    | [:]                                  || '2026-06-09T14:00'
        '2026-06-08T15:00' | 1    | day('2026-06-09', '09:00', '12:00')  || '2026-06-09T12:00'
        '2026-06-08T09:00' | 1    | day('2026-06-09', '10:00', '18:00')  || '2026-06-09T10:00'
        '2026-06-11T10:00' | 1    | HOLIDAY                              || '2026-06-15T10:00'
    }

    def "неположительное число дней"() {
        when:
        new WorkingTimeCalculator(calendar([:]), ZONE).addWorkingDays(moscow('2026-06-08T09:00'), 0)

        then:
        thrown(IllegalArgumentException)
    }

    private static Map<LocalDate, List<WorkInterval>> day(String date, String from, String to) {
        [(LocalDate.parse(date)): [interval(from, to)]]
    }

    private static WorkingCalendar calendar(Map<LocalDate, List<WorkInterval>> exceptions) {
        return { LocalDate date ->
            if (exceptions.containsKey(date)) {
                return exceptions.get(date)
            }
            return date.dayOfWeek.value <= 5 ? WEEKDAY : []
        } as WorkingCalendar
    }

    private static WorkInterval interval(String from, String to) {
        new WorkInterval(LocalTime.parse(from), LocalTime.parse(to))
    }

    private static moscow(String local) {
        LocalDateTime.parse(local).atZone(ZONE).toInstant()
    }
}
