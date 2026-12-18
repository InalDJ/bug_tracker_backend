package com.helpdesk.sla.service

import com.helpdesk.audit.service.SecurityEventService
import com.helpdesk.common.exception.ApiException
import com.helpdesk.sla.dto.CalendarExceptionDto
import com.helpdesk.sla.dto.WorkDayDto
import com.helpdesk.sla.dto.WorkScheduleDto
import com.helpdesk.sla.entity.CalendarException
import com.helpdesk.sla.entity.WorkScheduleDay
import com.helpdesk.sla.repository.CalendarExceptionRepository
import com.helpdesk.sla.repository.WorkScheduleRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import spock.lang.Specification

class CalendarServiceSpec extends Specification {

    static final LocalDate MONDAY = LocalDate.parse('2026-06-08')

    int scheduleLoads = 0
    List<CalendarException> storedExceptions = []

    WorkScheduleRepository scheduleRepository = Stub() {
        findAll() >> {
            scheduleLoads++
            (1..7).collect { scheduleDay(it) }
        }
    }
    CalendarExceptionRepository exceptionRepository = Stub() {
        findAll() >> { storedExceptions }
    }
    SecurityEventService securityEventService = Mock()

    CalendarService service = new CalendarService(scheduleRepository, exceptionRepository, securityEventService,
            Clock.fixed(Instant.parse('2026-06-08T09:00:00Z'), ZoneOffset.UTC), ZoneId.of('Europe/Moscow'))

    def "перерыв делит день на два интервала"() {
        expect:
        service.intervalsFor(MONDAY) == [interval('09:00', '13:00'), interval('14:00', '18:00')]
    }

    def "в выходной интервалов нет"() {
        expect:
        service.intervalsFor(LocalDate.parse('2026-06-06')).isEmpty()
    }

    def "исключение важнее графика"() {
        given:
        storedExceptions = [new CalendarException(exceptionDate: MONDAY, working: true,
                startTime: LocalTime.parse('10:00'), endTime: LocalTime.parse('12:00'))]

        expect:
        service.intervalsFor(MONDAY) == [interval('10:00', '12:00')]
    }

    def "данные загружаются один раз до сброса кэша"() {
        when:
        service.intervalsFor(MONDAY)
        service.intervalsFor(MONDAY)

        then:
        scheduleLoads == 1

        when:
        service.invalidate()
        service.intervalsFor(MONDAY)

        then:
        scheduleLoads == 2
    }

    def "в графике должно быть 7 дней"() {
        when:
        service.updateSchedule(null, new WorkScheduleDto((1..6).collect { dayDto(it, true) }))

        then:
        def e = thrown(ApiException)
        e.errors*.field() == ['days']
        0 * securityEventService._
    }

    def "конец рабочего дня раньше начала"() {
        given:
        def days = (1..7).collect { dayDto(it, true) }
        days[2] = new WorkDayDto(3, true, LocalTime.parse('18:00'), LocalTime.parse('09:00'), null, null)

        when:
        service.updateSchedule(null, new WorkScheduleDto(days))

        then:
        def e = thrown(ApiException)
        e.errors*.field() == ['days[2].endTime']
    }

    def "нужен хотя бы один рабочий день"() {
        when:
        service.updateSchedule(null, new WorkScheduleDto((1..7).collect { dayDto(it, false) }))

        then:
        def e = thrown(ApiException)
        e.status.value() == 422
        e.code == 'SCHEDULE_NO_WORKING_DAYS'
    }

    def "дата исключения должна совпадать с адресом"() {
        when:
        service.putException(null, '2026-06-08',
                new CalendarExceptionDto(LocalDate.parse('2026-06-09'), false, null, null, null, null, null))

        then:
        def e = thrown(ApiException)
        e.errors*.field() == ['date']
    }

    private static WorkScheduleDay scheduleDay(int number) {
        boolean working = number <= 5
        new WorkScheduleDay(dayOfWeek: number as short, working: working,
                startTime: working ? LocalTime.parse('09:00') : null,
                endTime: working ? LocalTime.parse('18:00') : null,
                breakStart: working ? LocalTime.parse('13:00') : null,
                breakEnd: working ? LocalTime.parse('14:00') : null)
    }

    private static WorkDayDto dayDto(int number, boolean working) {
        new WorkDayDto(number, working,
                working ? LocalTime.parse('09:00') : null,
                working ? LocalTime.parse('18:00') : null,
                null, null)
    }

    private static WorkInterval interval(String from, String to) {
        new WorkInterval(LocalTime.parse(from), LocalTime.parse(to))
    }
}
