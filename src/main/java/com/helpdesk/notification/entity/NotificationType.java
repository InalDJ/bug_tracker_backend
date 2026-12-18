package com.helpdesk.notification.entity;

import java.util.List;
import java.util.stream.Stream;

/** Коды шаблонов уведомлений и их переменные (приложение Ж). */
public enum NotificationType {

	TICKET_CREATED_REQUESTER("responseDueAt", "resolutionDueAt"),
	TICKET_CREATED_OPERATOR("routingResult", "assigneeName", "groupName"),
	TICKET_ASSIGNED_EXECUTOR("assigneeName", "groupName", "responseDueAt", "resolutionDueAt"),
	TICKET_STATUS_CHANGED_REQUESTER("comment"),
	TICKET_RESOLVED_REQUESTER("resolution"),
	TICKET_CLOSED_REQUESTER("resolution"),
	TICKET_COMMENT_REQUESTER("comment"),
	TICKET_COMMENT_STAFF("comment", "assigneeName"),
	TICKET_REOPENED_STAFF("comment", "assigneeName"),
	TICKET_ESCALATED("comment", "assigneeName", "groupName"),
	SLA_WARNING("assigneeName", "responseDueAt", "resolutionDueAt"),
	SLA_BREACHED("assigneeName", "responseDueAt", "resolutionDueAt"),
	SLA_DIGEST_OPERATOR(List.of("recipientName", "ticketsList"));

	private static final class Base {
		private static final List<String> VARIABLES = List.of("ticketNumber", "title", "requesterName", "createdAt",
				"category", "priority", "status", "ticketUrl", "recipientName");
	}

	private final List<String> variables;

	NotificationType(String... extras) {
		this.variables = Stream.concat(Base.VARIABLES.stream(), Stream.of(extras)).toList();
	}

	NotificationType(List<String> variables) {
		this.variables = variables;
	}

	public List<String> variables() {
		return variables;
	}
}
