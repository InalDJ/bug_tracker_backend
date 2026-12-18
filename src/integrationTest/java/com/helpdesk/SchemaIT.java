package com.helpdesk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class SchemaIT extends IntegrationTestBase {

	@Test
	void tablesExist() {
		List<String> tables = jdbc.queryForList(
				"SELECT tablename FROM pg_tables WHERE schemaname = 'public'", String.class);
		assertThat(tables).contains("users", "category", "executor_group", "user_group", "category_group",
				"ticket", "ticket_number_counter", "comment", "ticket_status_history", "ticket_event",
				"app_setting", "priority_matrix", "work_schedule", "calendar_exception",
				"notification_template", "email_outbox", "notification", "attachment", "security_event");
	}

	@Test
	void rootCategoryWithoutSlaIsRejected() {
		assertThatThrownBy(() -> jdbc.update("INSERT INTO category(name) VALUES ('x')"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void invalidDayOfWeekIsRejected() {
		assertThatThrownBy(() -> jdbc.update("INSERT INTO work_schedule(day_of_week, is_working) VALUES (8, false)"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void resolutionSlaShorterThanResponseIsRejected() {
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO category(name, sla_response_minutes, sla_resolution_minutes) VALUES ('a', 10, 5)"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}
}
