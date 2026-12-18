package com.helpdesk.sla;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.sla.service.SlaMonitoringService;
import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.ticket.dto.ChangeStatusRequest;
import com.helpdesk.ticket.dto.SlaState;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.dto.TicketEventDto;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.entity.TicketStatus;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Время - Europe/Moscow (UTC+3); 2030-06-03 - понедельник. */
class SlaMonitoringIT extends TicketTestBase {

	private static final Instant CREATED = Instant.parse("2030-06-03T07:00:00Z");
	private static final Instant RESPONSE_WARNING = Instant.parse("2030-06-03T07:48:00Z");
	private static final Instant RESPONSE_DUE = Instant.parse("2030-06-03T08:00:00Z");
	private static final Instant AFTER_RESPONSE_DUE = Instant.parse("2030-06-03T08:05:00Z");
	private static final Instant RESOLUTION_DUE = Instant.parse("2030-06-04T09:00:00Z");
	private static final Instant AFTER_RESOLUTION_DUE = Instant.parse("2030-06-04T10:00:00Z");

	@Autowired
	private SlaMonitoringService monitoring;

	@BeforeEach
	void prepare() {
		jdbc.update("UPDATE category SET sla_response_minutes = 60, sla_resolution_minutes = 600 WHERE id = ?",
				CATEGORY_ID);
		mutableClock.set(CREATED);
	}

	@Test
	void warningThenBreach() {
		TicketDto created = createTicket(requester);
		Long id = created.id();
		assertThat(created.sla().responseDueAt()).isEqualTo(RESPONSE_DUE);

		checkAt(RESPONSE_WARNING.minusSeconds(1));
		assertThat(timestamp(id, "response_warned_at")).isNull();
		assertThat(slaEvents(id)).isEmpty();

		checkAt(RESPONSE_WARNING);
		assertThat(timestamp(id, "response_warned_at")).isEqualTo(RESPONSE_WARNING);
		assertThat(slaEvents(id)).singleElement().satisfies(event -> {
			assertThat(event.type()).isEqualTo(TicketEventType.SLA_WARNING);
			assertThat(event.newValue()).isEqualTo("RESPONSE");
			assertThat(event.actor()).isNull();
		});
		assertThat(load(operator, id).sla().state()).isEqualTo(SlaState.WARNING);

		monitoring.check();
		assertThat(slaEvents(id)).hasSize(1);

		checkAt(AFTER_RESPONSE_DUE);
		assertThat(timestamp(id, "response_breached_at")).isEqualTo(RESPONSE_DUE);
		assertThat(slaEvents(id)).filteredOn(event -> event.type() == TicketEventType.SLA_BREACHED)
				.singleElement()
				.satisfies(event -> assertThat(event.newValue()).isEqualTo("RESPONSE"));
		assertThat(load(operator, id).sla().state()).isEqualTo(SlaState.BREACHED);
	}

	@Test
	void marksKeepVersionAndSurviveUserUpdate() {
		Long id = createTicket(requester).id();
		TicketDto before = load(operator, id);

		checkAt(AFTER_RESPONSE_DUE);
		TicketDto after = load(operator, id);
		assertThat(after.version()).isEqualTo(before.version());
		assertThat(after.updatedAt()).isEqualTo(before.updatedAt());

		patch(operator, "/api/tickets/" + id + "/status",
				new ChangeStatusRequest(TicketStatus.IN_PROGRESS, null, null, before.version()))
				.expectStatus().isOk();
		assertThat(timestamp(id, "response_warned_at")).isEqualTo(AFTER_RESPONSE_DUE);
		assertThat(timestamp(id, "response_breached_at")).isEqualTo(RESPONSE_DUE);
	}

	@Test
	void firstResponseBeforeDueGivesNoResponseMarks() {
		Long id = createTicket(requester).id();
		mutableClock.set(Instant.parse("2030-06-03T07:30:00Z"));
		addComment(operator, id, "Смотрим", false).expectStatus().is2xxSuccessful();

		checkAt(AFTER_RESPONSE_DUE);

		assertThat(timestamp(id, "response_warned_at")).isNull();
		assertThat(timestamp(id, "response_breached_at")).isNull();
		assertThat(slaEvents(id)).isEmpty();
	}

	@Test
	void cancelledTicketIsNotMarked() {
		Long id = createTicket(requester).id();
		moved(requester, id, TicketStatus.CANCELLED, null, null);

		checkAt(Instant.parse("2030-06-10T07:00:00Z"));

		assertThat(timestamp(id, "response_warned_at")).isNull();
		assertThat(timestamp(id, "resolution_warned_at")).isNull();
		assertThat(timestamp(id, "response_breached_at")).isNull();
		assertThat(timestamp(id, "resolution_breached_at")).isNull();
		assertThat(slaEvents(id)).isEmpty();
	}

	@Test
	void reopenedTicketBreachesResolutionByCheck() {
		Long id = resolvedAndReopened();

		checkAt(AFTER_RESOLUTION_DUE);

		assertThat(timestamp(id, "resolution_breached_at")).isEqualTo(RESOLUTION_DUE);
		assertThat(slaEvents(id))
				.filteredOn(event -> event.type() == TicketEventType.SLA_BREACHED
						&& "RESOLUTION".equals(event.newValue()))
				.hasSize(1);
	}

	@Test
	void secondResolutionAfterDueIsBreached() {
		Long id = resolvedAndReopened();
		mutableClock.set(AFTER_RESOLUTION_DUE);

		TicketDto resolved = moved(operator, id, TicketStatus.RESOLVED, null, "Исправлено повторно");

		assertThat(timestamp(id, "resolution_breached_at")).isEqualTo(RESOLUTION_DUE);
		assertThat(resolved.sla().state()).isEqualTo(SlaState.BREACHED);
	}

	/** Решена до срока и возвращена заявителем в работу. */
	private Long resolvedAndReopened() {
		Long id = createTicket(requester).id();
		mutableClock.set(Instant.parse("2030-06-03T07:30:00Z"));
		moved(operator, id, TicketStatus.IN_PROGRESS, null, null);
		TicketDto resolved = moved(operator, id, TicketStatus.RESOLVED, null, "Исправлено");
		assertThat(resolved.sla().state()).isEqualTo(SlaState.MET);
		assertThat(resolved.autoCloseAt()).isNotNull();
		TicketDto reopened = moved(requester, id, TicketStatus.IN_PROGRESS, "Не помогло", null);
		assertThat(reopened.autoCloseAt()).isNull();
		return id;
	}

	private void checkAt(Instant instant) {
		mutableClock.set(instant);
		monitoring.check();
	}

	private List<TicketEventDto> slaEvents(Long id) {
		return events(operator, id).stream()
				.filter(event -> event.type() == TicketEventType.SLA_WARNING
						|| event.type() == TicketEventType.SLA_BREACHED)
				.toList();
	}

	private Instant timestamp(Long id, String column) {
		OffsetDateTime value = jdbc.queryForObject("SELECT " + column + " FROM ticket WHERE id = ?",
				OffsetDateTime.class, id);
		return value == null ? null : value.toInstant();
	}
}
