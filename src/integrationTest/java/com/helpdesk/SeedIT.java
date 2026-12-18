package com.helpdesk;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SeedIT extends IntegrationTestBase {

	@Test
	void settings() {
		assertThat(count("SELECT count(*) FROM app_setting")).isEqualTo(8);
		assertThat(text("SELECT value FROM app_setting WHERE key = 'sla.warning_threshold_percent'")).isEqualTo("80");
	}

	@Test
	void priorityMatrix() {
		assertThat(count("SELECT count(*) FROM priority_matrix")).isEqualTo(9);
		assertThat(text("SELECT priority::text FROM priority_matrix WHERE impact = 'HIGH' AND urgency = 'HIGH'"))
				.isEqualTo("CRITICAL");
	}

	@Test
	void workSchedule() {
		assertThat(count("SELECT count(*) FROM work_schedule")).isEqualTo(7);
		assertThat(count("SELECT count(*) FROM work_schedule WHERE is_working")).isEqualTo(5);
	}

	@Test
	void notificationTemplates() {
		assertThat(count("SELECT count(*) FROM notification_template")).isEqualTo(13);
		assertThat(count("SELECT count(*) FROM notification_template WHERE is_enabled")).isEqualTo(13);
		assertThat(text("SELECT body FROM notification_template WHERE code = 'TICKET_CREATED_REQUESTER'"))
				.contains("\n\nСледить за заявкой: {{ticketUrl}}");
	}

	@Test
	void categories() {
		assertThat(count("SELECT count(*) FROM category")).isEqualTo(5);
		assertThat(count("SELECT count(*) FROM category WHERE parent_id IS NULL")).isEqualTo(5);
		assertThat(jdbc.queryForList("SELECT id FROM category ORDER BY id", Long.class))
				.containsExactly(1L, 2L, 3L, 4L, 5L);
	}

	private int count(String sql) {
		return jdbc.queryForObject(sql, Integer.class);
	}

	private String text(String sql) {
		return jdbc.queryForObject(sql, String.class);
	}
}
