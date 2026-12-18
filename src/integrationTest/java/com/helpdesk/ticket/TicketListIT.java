package com.helpdesk.ticket;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

class TicketListIT extends TicketTestBase {

	@Value("${app.timezone}")
	private ZoneId zone;

	private Long subcategoryId;
	private TicketDto cad;
	private TicketDto printer;
	private TicketDto network;

	@BeforeEach
	void createTickets() {
		subcategoryId = jdbc.queryForObject(
				"INSERT INTO category(name, parent_id) VALUES ('Подкатегория', ?) RETURNING id", Long.class,
				CATEGORY_ID);
		cad = createTicket(requester, "Не открывается AutoCAD", "Ошибка при запуске", CATEGORY_ID,
				TicketPriority.HIGH);
		printer = createTicket(requester, "Сломан принтер", "Принтер не печатает", subcategoryId, TicketPriority.LOW);
		network = createTicket(operator, "Нет сети", "Пропало соединение", null, null);
	}

	@Test
	void filters() {
		assertThat(listIds(operator, "/api/tickets?priority=HIGH")).containsExactly(cad.id());
		assertThat(listIds(operator, "/api/tickets?priority=HIGH&priority=LOW"))
				.containsExactlyInAnyOrder(cad.id(), printer.id());
		assertThat(listIds(operator, "/api/tickets?categoryId={id}", CATEGORY_ID))
				.containsExactlyInAnyOrder(cad.id(), printer.id());
		assertThat(listIds(operator, "/api/tickets?categoryId={id}", subcategoryId)).containsExactly(printer.id());

		moved(operator, printer.id(), TicketStatus.IN_PROGRESS, null, null);

		assertThat(listIds(operator, "/api/tickets?status=IN_PROGRESS")).containsExactly(printer.id());
		assertThat(listIds(operator, "/api/tickets?unassigned=true"))
				.containsExactlyInAnyOrder(cad.id(), network.id());
		assertThat(listIds(operator, "/api/tickets?mine=true"))
				.containsExactlyInAnyOrder(printer.id(), network.id());
	}

	@Test
	void createdPeriod() {
		LocalDate day = cad.createdAt().atZone(zone).toLocalDate();
		LocalDate last = network.createdAt().atZone(zone).toLocalDate();

		assertThat(listIds(operator, "/api/tickets?createdFrom={from}&createdTo={to}", day.toString(), last.toString()))
				.hasSize(3);
		assertThat(listIds(operator, "/api/tickets?createdTo={to}", day.minusDays(1).toString())).isEmpty();
		assertThat(listIds(operator, "/api/tickets?createdFrom={from}", last.plusDays(1).toString())).isEmpty();
	}

	@Test
	void textSearch() {
		assertThat(listIds(operator, "/api/tickets?q={q}", printer.number())).containsExactly(printer.id());
		assertThat(listIds(operator, "/api/tickets?q={q}", String.valueOf(network.id()))).contains(network.id());
		assertThat(listIds(operator, "/api/tickets?q={q}", "принтер")).containsExactly(printer.id());
	}

	@Test
	void slaFilterAndCounters() {
		slaDates(cad.id(), "-2 hours", "-1 hour");
		slaDates(printer.id(), "-1 hour", "1 day");
		slaDates(network.id(), "1 day", "2 days");

		assertThat(listIds(operator, "/api/tickets?sla=BREACHED")).containsExactly(cad.id());
		assertThat(listIds(operator, "/api/tickets?sla=WARNING")).containsExactly(printer.id());
		assertThat(listIds(operator, "/api/tickets?sla=OK")).containsExactly(network.id());
		get(operator, "/api/tickets/counters").expectStatus().isOk()
				.expectBody()
				.jsonPath("$.unassigned").isEqualTo(3)
				.jsonPath("$.myActive").isEqualTo(1)
				.jsonPath("$.awaitingRequester").isEqualTo(0)
				.jsonPath("$.resolvedAwaitingConfirmation").isEqualTo(0)
				.jsonPath("$.slaWarning").isEqualTo(1)
				.jsonPath("$.slaBreached").isEqualTo(1);
	}

	@Test
	void sorting() {
		assertThat(listIds(operator, "/api/tickets")).containsExactly(cad.id(), network.id(), printer.id());
		assertThat(listIds(requester, "/api/tickets")).containsExactly(printer.id(), cad.id());
		get(operator, "/api/tickets?sortBy=nonExistentField").expectStatus().isBadRequest()
				.expectBody().jsonPath("$.code").isEqualTo("INVALID_SORT_FIELD");
	}

	/** Сдвигает сроки предупреждения и нарушения (обе пары) относительно текущего времени. */
	private void slaDates(Long id, String warning, String due) {
		jdbc.update("UPDATE ticket SET response_warning_at = now() + CAST(? AS interval), "
				+ "response_due_at = now() + CAST(? AS interval), "
				+ "resolution_warning_at = now() + CAST(? AS interval), "
				+ "resolution_due_at = now() + CAST(? AS interval) WHERE id = ?",
				warning, due, warning, due, id);
	}
}
