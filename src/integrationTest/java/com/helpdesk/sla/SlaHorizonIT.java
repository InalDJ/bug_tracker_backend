package com.helpdesk.sla;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.TicketPriority;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class SlaHorizonIT extends TicketTestBase {

	@Test
	void deadlineBeyondHorizonIsCapped() {
		jdbc.update("UPDATE app_setting SET value = '10.0' WHERE key = 'sla.priority_factor.CRITICAL'");
		Long categoryId = jdbc.queryForObject(
				"SELECT id FROM category WHERE parent_id IS NULL AND name LIKE 'Прочие%'", Long.class);
		jdbc.update("UPDATE category SET sla_response_minutes = 525600, sla_resolution_minutes = 525600 WHERE id = ?",
				categoryId);

		TicketDto ticket = createTicket(requester, "Долгий срок", "Описание", categoryId, TicketPriority.CRITICAL);

		assertThat(ticket.sla().resolutionDueAt()).isAfter(ticket.createdAt().plus(Duration.ofDays(3000)));
	}
}
