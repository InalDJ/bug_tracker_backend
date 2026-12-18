package com.helpdesk.report.service

import com.helpdesk.report.dto.AssigneeReportRowDto
import com.helpdesk.report.dto.CategoryReportRowDto
import com.helpdesk.report.dto.PriorityReportRowDto
import com.helpdesk.report.dto.ReportGranularity
import com.helpdesk.report.dto.ReportPeriodDto
import com.helpdesk.report.dto.ReportRatingDto
import com.helpdesk.report.dto.ReportSlaDto
import com.helpdesk.report.dto.ReportSummaryDto
import com.helpdesk.report.dto.TimelinePointDto
import com.helpdesk.ticket.entity.TicketPriority
import java.time.LocalDate
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.FillPatternType
import org.apache.poi.ss.usermodel.IndexedColors
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import spock.lang.Shared
import spock.lang.Specification

class ReportWorkbookBuilderSpec extends Specification {

    static final Map<String, List<String>> HEADERS = [
            'Сводка'         : ['Показатель', 'Значение'],
            'По категориям'  : ['Категория', 'Всего заявок', 'Среднее время закрытия (мин.)', 'Нарушений SLA'],
            'Динамика'       : ['Дата', 'Количество'],
            'По приоритетам' : ['Приоритет', 'Всего заявок', 'Закрыто', 'Среднее время закрытия (мин.)',
                                'Нарушений SLA'],
            'По исполнителям': ['Исполнитель', 'Назначено', 'Закрыто', 'Среднее время закрытия (мин.)',
                                'Нарушений SLA']
    ]

    @Shared
    XSSFWorkbook workbook

    def setupSpec() {
        def summary = new ReportSummaryDto(
                new ReportPeriodDto(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), ReportGranularity.DAY),
                3, [:], 1, 90.5d, null, new ReportSlaDto(1, 1, 0, 100.0d, 2), new ReportRatingDto(null, 0),
                [new CategoryReportRowDto(null, 'Без категории', 3, 1, null, 0, null)],
                [new PriorityReportRowDto(TicketPriority.CRITICAL, 2, 1, 90.5d, 0),
                 new PriorityReportRowDto(TicketPriority.LOW, 1, 0, null, 0)],
                [new AssigneeReportRowDto(5, 'Анна Петрова', 2, 1, 90.5d, 0)],
                [new TimelinePointDto(LocalDate.of(2026, 6, 1), 3, 1)])
        workbook = new XSSFWorkbook(new ByteArrayInputStream(ReportWorkbookBuilder.build(summary)))
    }

    def cleanupSpec() {
        workbook.close()
    }

    def "пять листов в заданном порядке"() {
        expect:
        (0..<workbook.numberOfSheets).collect { workbook.getSheetName(it) } == HEADERS.keySet() as List
    }

    def "заголовки листа '#name': текст, стиль и ширина"() {
        given:
        def sheet = workbook.getSheet(name)
        def cells = (0..<header.size()).collect { sheet.getRow(0).getCell(it) }

        expect:
        cells*.stringCellValue == header
        cells.every { workbook.getFontAt(it.cellStyle.fontIndex).bold }
        cells.every { it.cellStyle.fillPattern == FillPatternType.SOLID_FOREGROUND }
        cells.every { it.cellStyle.fillForegroundColor == IndexedColors.GREY_25_PERCENT.index }
        (0..<header.size()).every { sheet.getColumnWidth(it) >= header[it].length() * 256 }

        where:
        name << HEADERS.keySet()
        header << HEADERS.values()
    }

    def "сводка: период, числа и пустые значения"() {
        given:
        def sheet = workbook.getSheet('Сводка')

        expect:
        sheet.lastRowNum == 10
        sheet.getRow(1).getCell(1).stringCellValue == '01.06.2026 - 30.06.2026'
        sheet.getRow(2).getCell(1).cellType == CellType.NUMERIC
        sheet.getRow(2).getCell(1).numericCellValue == 3d
        sheet.getRow(4).getCell(1).numericCellValue == 90.5d
        sheet.getRow(5).getCell(1) == null
        sheet.getRow(8).getCell(1).numericCellValue == 2d
        sheet.getRow(9).getCell(1) == null
    }

    def "строки разбивок и динамики"() {
        expect:
        workbook.getSheet('По категориям').getRow(1).getCell(0).stringCellValue == 'Без категории'
        workbook.getSheet('По категориям').getRow(1).getCell(1).cellType == CellType.NUMERIC
        workbook.getSheet('По категориям').getRow(1).getCell(2) == null
        workbook.getSheet('Динамика').getRow(1).getCell(0).stringCellValue == '01.06.2026'
        workbook.getSheet('Динамика').getRow(1).getCell(1).numericCellValue == 3d
        workbook.getSheet('По приоритетам').getRow(1).getCell(0).stringCellValue == 'Критический'
        workbook.getSheet('По приоритетам').getRow(2).getCell(0).stringCellValue == 'Низкий'
        workbook.getSheet('По исполнителям').getRow(1).getCell(0).stringCellValue == 'Анна Петрова'
        workbook.getSheet('По исполнителям').getRow(1).getCell(3).numericCellValue == 90.5d
    }

    def "имя файла"() {
        expect:
        ReportWorkbookBuilder.fileName(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)) ==
                'report_20260601_20260630.xlsx'
    }
}
