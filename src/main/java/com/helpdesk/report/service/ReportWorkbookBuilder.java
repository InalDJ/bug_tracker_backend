package com.helpdesk.report.service;

import com.helpdesk.notification.service.TemplateVariables;
import com.helpdesk.report.dto.ReportSummaryDto;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Файл xlsx отчета; листы и строки - как в мок-генераторе frontend. */
public final class ReportWorkbookBuilder {

	private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
	private static final DateTimeFormatter CELL_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
	private static final int MIN_WIDTH = 10;
	private static final int MAX_WIDTH = 80;

	private ReportWorkbookBuilder() {
	}

	public static String fileName(LocalDate start, LocalDate end) {
		return "report_" + FILE_DATE.format(start) + "_" + FILE_DATE.format(end) + ".xlsx";
	}

	public static byte[] build(ReportSummaryDto s) {
		try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			CellStyle header = headerStyle(workbook);
			sheet(workbook, header, "Сводка", List.of("Показатель", "Значение"), List.of(
					row("Период", CELL_DATE.format(s.period().start()) + " - " + CELL_DATE.format(s.period().end())),
					row("Всего заявок", s.total()),
					row("Закрыто", s.closed()),
					row("Среднее время закрытия (мин.)", s.avgResolutionMinutes()),
					row("Среднее время первой реакции (мин.)", s.avgFirstResponseMinutes()),
					row("Соблюдение SLA (%)", s.sla().compliancePercent()),
					row("Нарушений SLA", s.sla().breached()),
					row("Нарушений реакции", s.sla().responseBreached()),
					row("Средняя оценка", s.rating().avgRating()),
					row("Оценок", s.rating().ratedCount())));
			sheet(workbook, header, "По категориям",
					List.of("Категория", "Всего заявок", "Среднее время закрытия (мин.)", "Нарушений SLA"),
					s.byCategory().stream()
							.map(r -> row(r.categoryName(), r.total(), r.avgResolutionMinutes(), r.slaBreaches()))
							.toList());
			sheet(workbook, header, "Динамика", List.of("Дата", "Количество"),
					s.timeline().stream().map(r -> row(CELL_DATE.format(r.bucketStart()), r.created())).toList());
			sheet(workbook, header, "По приоритетам",
					List.of("Приоритет", "Всего заявок", "Закрыто", "Среднее время закрытия (мин.)", "Нарушений SLA"),
					s.byPriority().stream()
							.map(r -> row(TemplateVariables.PRIORITY_LABEL.get(r.priority()), r.total(), r.closed(),
									r.avgResolutionMinutes(), r.slaBreaches()))
							.toList());
			sheet(workbook, header, "По исполнителям",
					List.of("Исполнитель", "Назначено", "Закрыто", "Среднее время закрытия (мин.)", "Нарушений SLA"),
					s.byAssignee().stream()
							.map(r -> row(r.fullName(), r.assigned(), r.closed(), r.avgResolutionMinutes(),
									r.slaBreaches()))
							.toList());
			workbook.write(out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static CellStyle headerStyle(XSSFWorkbook workbook) {
		Font font = workbook.createFont();
		font.setBold(true);
		CellStyle style = workbook.createCellStyle();
		style.setFont(font);
		style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
		style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
		return style;
	}

	private static List<Object> row(Object... values) {
		return Arrays.asList(values);
	}

	private static void sheet(XSSFWorkbook workbook, CellStyle headerStyle, String name, List<String> header,
			List<List<Object>> rows) {
		Sheet sheet = workbook.createSheet(name);
		int[] lengths = new int[header.size()];
		Row headerRow = sheet.createRow(0);
		for (int column = 0; column < header.size(); column++) {
			Cell cell = headerRow.createCell(column);
			cell.setCellValue(header.get(column));
			cell.setCellStyle(headerStyle);
			lengths[column] = header.get(column).length();
		}
		for (int index = 0; index < rows.size(); index++) {
			Row row = sheet.createRow(index + 1);
			List<Object> values = rows.get(index);
			for (int column = 0; column < values.size(); column++) {
				Object value = values.get(column);
				// пустое значение - ячейка не создается
				if (value == null) {
					continue;
				}
				if (value instanceof Number number) {
					row.createCell(column).setCellValue(number.doubleValue());
				} else {
					row.createCell(column).setCellValue(value.toString());
				}
				lengths[column] = Math.max(lengths[column], value.toString().length());
			}
		}
		// без autoSizeColumn: он зависит от шрифтов машины
		for (int column = 0; column < lengths.length; column++) {
			sheet.setColumnWidth(column, Math.clamp(lengths[column] + 2, MIN_WIDTH, MAX_WIDTH) * 256);
		}
	}
}
