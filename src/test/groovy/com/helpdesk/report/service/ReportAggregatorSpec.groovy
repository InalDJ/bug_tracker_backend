package com.helpdesk.report.service

import com.helpdesk.report.dto.AssigneeReportRowDto
import com.helpdesk.report.dto.CategoryReportRowDto
import com.helpdesk.report.dto.PriorityReportRowDto
import com.helpdesk.report.dto.ReportGranularity
import com.helpdesk.report.dto.ReportRatingDto
import com.helpdesk.report.dto.ReportSlaDto
import com.helpdesk.report.dto.ReportSummaryDto
import com.helpdesk.report.repository.ReportTicketRow
import com.helpdesk.ticket.entity.TicketPriority
import com.helpdesk.ticket.entity.TicketStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import spock.lang.Specification

class ReportAggregatorSpec extends Specification {

    static final ZoneId ZONE = ZoneId.of('Europe/Moscow')

    static final Map STATION = [id: 1L, name: 'Рабочая станция']
    static final Map NETWORK = [id: 2L, name: 'Сети']
    static final Map ACCESS = [id: 3L, name: 'Доступ']

    static final Map BORIS = [id: 10L, name: 'Борис']
    static final Map ANNA = [id: 11L, name: 'Анна']
    static final Map VICTOR = [id: 12L, name: 'Виктор']

    private static ReportTicketRow row(Map a) {
        Instant created = Instant.parse(a.created as String)
        new ReportTicketRow(a.id as long, a.status as TicketStatus, (a.priority ?: TicketPriority.MEDIUM) as TicketPriority,
                a.cat?.id as Long, a.cat?.name as String, a.assignee?.id as Long, a.assignee?.name as String, created,
                a.response == null ? null : created.plusMillis((a.response * 60_000) as long),
                a.resolved == null ? null : created.plusMillis((a.resolved * 60_000) as long),
                a.responseBreached ?: false, a.breached ?: false, a.rating as Integer)
    }

    private static List<ReportTicketRow> fixture() {
        [
                row(id: 1, status: TicketStatus.CLOSED, priority: TicketPriority.HIGH, cat: STATION, assignee: BORIS,
                        created: '2026-06-01T07:00:00Z', response: 10, resolved: 60, rating: 5),
                row(id: 2, status: TicketStatus.CLOSED, priority: TicketPriority.HIGH, cat: STATION, assignee: BORIS,
                        created: '2026-06-01T08:00:00Z', response: 20, resolved: 120, breached: true, rating: 4),
                row(id: 3, status: TicketStatus.IN_PROGRESS, cat: STATION, assignee: BORIS,
                        created: '2026-06-02T07:00:00Z', response: 30, breached: true),
                row(id: 4, status: TicketStatus.NEW, priority: TicketPriority.LOW, cat: STATION,
                        created: '2026-06-01T21:30:00Z', responseBreached: true),
                row(id: 5, status: TicketStatus.CLOSED, cat: NETWORK, assignee: ANNA,
                        created: '2026-06-03T07:00:00Z', response: 15, resolved: 30, rating: 4),
                row(id: 6, status: TicketStatus.RESOLVED, cat: NETWORK, assignee: ANNA,
                        created: '2026-06-03T08:00:00Z', response: 25, resolved: 500),
                row(id: 7, status: TicketStatus.AWAITING_REQUESTER, priority: TicketPriority.CRITICAL, cat: NETWORK,
                        assignee: ANNA, created: '2026-06-04T07:00:00Z', response: 5, responseBreached: true),
                row(id: 8, status: TicketStatus.CANCELLED, priority: TicketPriority.LOW, cat: ACCESS,
                        created: '2026-06-04T08:00:00Z'),
                row(id: 9, status: TicketStatus.NEW, priority: TicketPriority.LOW, cat: ACCESS,
                        created: '2026-06-05T07:00:00Z'),
                row(id: 10, status: TicketStatus.NEW, cat: ACCESS, created: '2026-06-05T08:00:00Z'),
                row(id: 11, status: TicketStatus.NEW, priority: TicketPriority.HIGH, created: '2026-06-06T07:00:00Z'),
                row(id: 12, status: TicketStatus.IN_PROGRESS, priority: TicketPriority.CRITICAL, assignee: VICTOR,
                        created: '2026-06-07T07:00:00Z')
        ]
    }

    private static ReportSummaryDto summarize(String start, String end, ReportGranularity granularity,
            List<ReportTicketRow> rows, List<String> closedAt = []) {
        ReportAggregator.summarize(new ReportQuery(LocalDate.parse(start), LocalDate.parse(end), granularity), rows,
                closedAt.collect { Instant.parse(it) }, ZONE)
    }

    private static ReportSummaryDto week() {
        summarize('2026-06-01', '2026-06-07', ReportGranularity.DAY, fixture(),
                ['2026-06-01T09:00:00Z', '2026-06-01T21:30:00Z', '2026-06-03T10:00:00Z', '2026-06-03T11:00:00Z'])
    }

    def "итоги, статусы, SLA и оценки"() {
        when:
        def s = week()

        then:
        s.total() == 12
        s.closed() == 3
        s.byStatus().keySet() as List == TicketStatus.values() as List
        s.byStatus().values() as List == [4L, 2L, 1L, 1L, 3L, 1L]
        s.avgResolutionMinutes() == 70.0d
        s.avgFirstResponseMinutes() == 17.5d
        s.sla() == new ReportSlaDto(3, 2, 1, 66.7d, 2)
        s.rating() == new ReportRatingDto(4.33d, 3)
    }

    def "категории: свертка в корень, без категории, сортировка"() {
        expect:
        week().byCategory() == [
                new CategoryReportRowDto(1L, 'Рабочая станция', 4, 2, 90.0d, 2, 20.0d),
                new CategoryReportRowDto(3L, 'Доступ', 3, 0, null, 0, null),
                new CategoryReportRowDto(2L, 'Сети', 3, 1, 30.0d, 0, 15.0d),
                new CategoryReportRowDto(null, 'Без категории', 2, 0, null, 0, null)
        ]
    }

    def "приоритеты: при равенстве - по подписи"() {
        expect:
        week().byPriority() == [
                new PriorityReportRowDto(TicketPriority.MEDIUM, 4, 1, 30.0d, 1),
                new PriorityReportRowDto(TicketPriority.HIGH, 3, 2, 90.0d, 1),
                new PriorityReportRowDto(TicketPriority.LOW, 3, 0, null, 0),
                new PriorityReportRowDto(TicketPriority.CRITICAL, 2, 0, null, 0)
        ]
    }

    def "исполнители: без исполнителя не учитываются, при равенстве - по имени"() {
        expect:
        week().byAssignee() == [
                new AssigneeReportRowDto(11, 'Анна', 3, 1, 30.0d, 0),
                new AssigneeReportRowDto(10, 'Борис', 3, 2, 90.0d, 2),
                new AssigneeReportRowDto(12, 'Виктор', 1, 0, null, 0)
        ]
    }

    def "динамика по дням в поясе приложения"() {
        when:
        def timeline = week().timeline()

        then:
        timeline*.bucketStart() == (1..7).collect { LocalDate.of(2026, 6, it) }
        timeline*.created() == [2L, 2L, 2L, 2L, 2L, 1L, 1L]
        timeline*.closed() == [1L, 1L, 2L, 0L, 0L, 0L, 0L]
    }

    def "граница суток считается по поясу приложения"() {
        when:
        def s = summarize('2026-06-01', '2026-06-02', ReportGranularity.DAY,
                [row(id: 1, status: TicketStatus.NEW, created: '2026-06-01T21:30:00Z')])

        then:
        s.timeline()*.created() == [0L, 1L]
    }

    def "неделя начинается с понедельника до начала периода, пустые бакеты с нулями"() {
        when:
        def s = summarize('2026-06-03', '2026-06-16', ReportGranularity.WEEK,
                [row(id: 1, status: TicketStatus.NEW, created: '2026-06-03T07:00:00Z')], ['2026-06-15T07:00:00Z'])

        then:
        s.timeline()*.bucketStart() == ['2026-06-01', '2026-06-08', '2026-06-15'].collect { LocalDate.parse(it) }
        s.timeline()*.created() == [1L, 0L, 0L]
        s.timeline()*.closed() == [0L, 0L, 1L]
    }

    def "месяц начинается с первого числа"() {
        when:
        def s = summarize('2026-05-15', '2026-07-10', ReportGranularity.MONTH,
                [row(id: 1, status: TicketStatus.NEW, created: '2026-06-20T07:00:00Z')])

        then:
        s.timeline()*.bucketStart() == ['2026-05-01', '2026-06-01', '2026-07-01'].collect { LocalDate.parse(it) }
        s.timeline()*.created() == [0L, 1L, 0L]
    }

    def "половина десятой округляется вверх"() {
        when:
        def s = summarize('2026-06-01', '2026-06-01', ReportGranularity.DAY, [
                row(id: 1, status: TicketStatus.CLOSED, created: '2026-06-01T07:00:00Z', resolved: 1),
                row(id: 2, status: TicketStatus.CLOSED, created: '2026-06-01T07:00:00Z', resolved: 1.1)
        ])

        then:
        s.avgResolutionMinutes() == 1.1d
    }

    def "без закрытых: compliance null, нарушение активной заявки только в разбивках"() {
        when:
        def s = summarize('2026-06-01', '2026-06-01', ReportGranularity.DAY,
                [row(id: 1, status: TicketStatus.IN_PROGRESS, created: '2026-06-01T07:00:00Z', breached: true)])

        then:
        s.sla() == new ReportSlaDto(0, 0, 0, null, 0)
        s.rating() == new ReportRatingDto(null, 0)
        s.avgResolutionMinutes() == null
        s.avgFirstResponseMinutes() == null
        s.byCategory()*.slaBreaches() == [1L]
        s.byPriority()*.slaBreaches() == [1L]
    }

    def "пустая когорта"() {
        when:
        def s = summarize('2026-06-01', '2026-06-02', ReportGranularity.DAY, [])

        then:
        s.total() == 0
        s.byStatus().values() as List == [0L] * 6
        s.byCategory().empty
        s.byPriority().empty
        s.byAssignee().empty
        s.timeline().size() == 2
    }
}
