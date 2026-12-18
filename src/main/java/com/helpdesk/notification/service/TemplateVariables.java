package com.helpdesk.notification.service;

import static java.util.Map.entry;

import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** Подписи, перечень переменных и значения для предпросмотра. */
public final class TemplateVariables {

	/** Тексты совпадают с подписями бейджей интерфейса. */
	public static final Map<TicketStatus, String> STATUS_LABEL = Map.of(
			TicketStatus.NEW, "Новая",
			TicketStatus.IN_PROGRESS, "В работе",
			TicketStatus.AWAITING_REQUESTER, "Ожидание",
			TicketStatus.RESOLVED, "Решена",
			TicketStatus.CLOSED, "Закрыта",
			TicketStatus.CANCELLED, "Отменена");

	public static final Map<TicketPriority, String> PRIORITY_LABEL = Map.of(
			TicketPriority.CRITICAL, "Критический",
			TicketPriority.HIGH, "Высокий",
			TicketPriority.MEDIUM, "Средний",
			TicketPriority.LOW, "Низкий");

	public static final List<String> EMPTY_KEYS = List.of("ticketNumber", "title", "requesterName", "recipientName",
			"createdAt", "responseDueAt", "resolutionDueAt", "category", "priority", "status", "assigneeName",
			"groupName", "resolution", "comment", "ticketUrl", "routingResult", "ticketsList");

	public static final Map<String, String> SAMPLE = Map.ofEntries(
			entry("ticketNumber", "20260610-0042"),
			entry("title", "Не печатает принтер в бухгалтерии"),
			entry("requesterName", "Иван Петров"),
			entry("recipientName", "Иван Петров"),
			entry("createdAt", "10.06.2026 09:15"),
			entry("category", "Рабочая станция и периферия / Принтеры и плоттеры"),
			entry("priority", "Средний"),
			entry("status", "В работе"),
			entry("assigneeName", "Сергей Морозов"),
			entry("groupName", "Рабочие станции"),
			entry("responseDueAt", "10.06.2026 13:15"),
			entry("resolutionDueAt", "11.06.2026 14:15"),
			entry("resolution", "Заменен картридж, печать проверена."),
			entry("comment", "Уточните, пожалуйста, модель принтера."),
			entry("ticketUrl", "https://helpdesk.example.local/tickets/42"),
			entry("routingResult", "назначено группе «Рабочие станции», исполнитель Сергей Морозов"),
			entry("ticketsList",
					"- 20260610-0042 «Не печатает принтер в бухгалтерии»: решить до 11.06.2026 14:15 (под угрозой)\n"
							+ "- 20260610-0043 «Нет доступа к сетевой папке»: решить до 10.06.2026 18:00 (нарушен)"));

	public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

	private TemplateVariables() {
	}
}
