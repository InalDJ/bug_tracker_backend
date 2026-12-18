package com.helpdesk.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.sla.service.SlaMonitoringService;
import com.helpdesk.ticket.dto.EscalateRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.service.AutoCloseJob;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Время - Europe/Moscow (UTC+3); 2030-06-03 - понедельник. */
class NotificationFlowIT extends NotificationTestBase {

	private static final Instant CREATED = Instant.parse("2030-06-03T07:00:00Z");

	@Autowired
	private SlaMonitoringService slaMonitoringService;

	@Autowired
	private AutoCloseJob autoCloseJob;

	@BeforeEach
	void prepare() {
		jdbc.update("UPDATE category SET sla_response_minutes = 60, sla_resolution_minutes = 600 WHERE id = ?",
				CATEGORY_ID);
		mutableClock.set(CREATED);
	}

	@Test
	void creationWithRouting() throws Exception {
		route();

		created();

		assertThat(emails("TICKET_CREATED_REQUESTER", requester)).isEqualTo(1);
		assertThat(inApp("TICKET_CREATED_REQUESTER", requester)).isZero();
		assertThat(emails("TICKET_CREATED_OPERATOR", operator)).isEqualTo(1);
		assertThat(inApp("TICKET_CREATED_OPERATOR", operator)).isEqualTo(1);
		assertThat(emails("TICKET_ASSIGNED_EXECUTOR", executor)).isEqualTo(1);
		assertThat(inApp("TICKET_ASSIGNED_EXECUTOR", executor)).isEqualTo(1);
		sendAll(3);
		assertThat(mailTo(operator)).contains("назначено группе «Поддержка», исполнитель executor");
	}

	@Test
	void assignment() {
		Long first = group("Первая");
		addToGroup(executor, first);
		User second = user("executor2", UserRole.EXECUTOR);
		Long other = group("Вторая");
		addToGroup(second, other);
		Long id = created();
		clearNotifications();

		assign(operator, id, executor.getId(), first).expectStatus().isOk();
		awaitNotifications();
		assertThat(emails("TICKET_ASSIGNED_EXECUTOR", executor)).isEqualTo(1);
		assertThat(inApp("TICKET_ASSIGNED_EXECUTOR", executor)).isEqualTo(1);

		clearNotifications();
		assign(operator, id, null, other).expectStatus().isOk();
		awaitNotifications();
		assertThat(emails("TICKET_ASSIGNED_EXECUTOR", second)).isEqualTo(1);
		assertThat(emails("TICKET_ASSIGNED_EXECUTOR", executor)).isZero();

		clearNotifications();
		assign(second, id, second.getId(), other).expectStatus().isOk();
		awaitNotifications();
		assertThat(rows("TICKET_ASSIGNED_EXECUTOR")).isZero();
	}

	@Test
	void statusChanges() {
		route();
		Long id = created();
		clearNotifications();

		move(operator, id, TicketStatus.IN_PROGRESS, null, null);
		assertThat(emails("TICKET_STATUS_CHANGED_REQUESTER", requester)).isEqualTo(1);
		outboxSender.sendDue();
		assertThat(greenMail.getReceivedMessages()).isEmpty();

		move(operator, id, TicketStatus.RESOLVED, null, "Исправлено");
		assertThat(emails("TICKET_STATUS_CHANGED_REQUESTER", requester)).isZero();
		assertThat(inApp("TICKET_STATUS_CHANGED_REQUESTER", requester)).isEqualTo(1);
		mutableClock.advance(Duration.ofSeconds(61));
		sendAll(1);

		clearNotifications();
		move(requester, id, TicketStatus.IN_PROGRESS, "Не помогло", null);
		assertThat(emails("TICKET_REOPENED_STAFF", executor)).isEqualTo(1);
		assertThat(inApp("TICKET_REOPENED_STAFF", operator)).isEqualTo(1);
		assertThat(rows("TICKET_STATUS_CHANGED_REQUESTER")).isZero();
		assertThat(emails("TICKET_REOPENED_STAFF", requester)).isZero();

		move(operator, id, TicketStatus.RESOLVED, null, "Исправлено повторно");
		clearNotifications();
		move(operator, id, TicketStatus.CLOSED, "Подтверждено по телефону", null);
		assertThat(emails("TICKET_CLOSED_REQUESTER", requester)).isEqualTo(1);
		assertThat(inApp("TICKET_CLOSED_REQUESTER", requester)).isEqualTo(1);
	}

	@Test
	void statusEmailIsDelayed() {
		route();
		Long id = created();
		clearNotifications();

		move(operator, id, TicketStatus.IN_PROGRESS, null, null);
		outboxSender.sendDue();
		assertThat(greenMail.getReceivedMessages()).isEmpty();

		mutableClock.advance(Duration.ofSeconds(61));
		sendAll(1);
	}

	@Test
	void comments() {
		route();
		Long id = created();

		clearNotifications();
		comment(requester, id, false);
		assertThat(emails("TICKET_COMMENT_STAFF", executor)).isEqualTo(1);
		assertThat(rows("TICKET_COMMENT_REQUESTER")).isZero();

		clearNotifications();
		comment(operator, id, false);
		assertThat(emails("TICKET_COMMENT_REQUESTER", requester)).isEqualTo(1);
		assertThat(inApp("TICKET_COMMENT_REQUESTER", requester)).isEqualTo(1);

		clearNotifications();
		comment(operator, id, true);
		assertThat(allRows()).isZero();

		move(operator, id, TicketStatus.IN_PROGRESS, null, null);
		move(operator, id, TicketStatus.AWAITING_REQUESTER, "Уточните модель", null);
		clearNotifications();
		comment(requester, id, false);
		assertThat(rows("TICKET_COMMENT_STAFF")).isPositive().isEqualTo(allRows());
	}

	@Test
	void escalation() {
		route();
		Long id = created();
		clearNotifications();

		post(admin, "/api/tickets/" + id + "/escalate", new EscalateRequest("Срочно", null))
				.expectStatus().is2xxSuccessful();
		awaitNotifications();

		assertThat(emails("TICKET_ESCALATED", executor)).isEqualTo(1);
		assertThat(inApp("TICKET_ESCALATED", operator)).isEqualTo(1);
		assertThat(emails("TICKET_ESCALATED", admin)).isZero();
		assertThat(inApp("TICKET_ESCALATED", admin)).isZero();
	}

	@Test
	void slaMarks() {
		route();
		created();
		clearNotifications();

		check(Instant.parse("2030-06-03T07:48:00Z"));
		assertThat(emails("SLA_WARNING", executor)).isEqualTo(1);
		assertThat(inApp("SLA_WARNING", executor)).isEqualTo(1);
		assertThat(inApp("SLA_WARNING", admin)).isEqualTo(1);
		assertThat(emails("SLA_WARNING", admin)).isZero();
		assertThat(emails("SLA_DIGEST_OPERATOR", operator)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox"
				+ " WHERE template_code = 'SLA_DIGEST_OPERATOR' AND ticket_id IS NULL", Integer.class)).isEqualTo(1);

		clearNotifications();
		check(Instant.parse("2030-06-03T08:05:00Z"));
		assertThat(emails("SLA_BREACHED", executor)).isEqualTo(1);
		assertThat(emails("SLA_BREACHED", admin)).isEqualTo(1);
		assertThat(inApp("SLA_BREACHED", admin)).isEqualTo(1);
		assertThat(inApp("SLA_DIGEST_OPERATOR", operator)).isEqualTo(1);
	}

	@Test
	void autoClose() {
		route();
		Long id = created();
		move(operator, id, TicketStatus.IN_PROGRESS, null, null);
		TicketDto resolved = move(operator, id, TicketStatus.RESOLVED, null, "Исправлено");
		clearNotifications();

		mutableClock.set(resolved.autoCloseAt().plusSeconds(1));
		autoCloseJob.closeDue();
		awaitNotifications();

		assertThat(emails("TICKET_CLOSED_REQUESTER", requester)).isEqualTo(1);
	}

	@Test
	void disabledTemplateGivesNothing() {
		jdbc.update("UPDATE notification_template SET is_enabled = false WHERE code = 'TICKET_CREATED_OPERATOR'");

		created();

		assertThat(rows("TICKET_CREATED_OPERATOR")).isZero();
		assertThat(emails("TICKET_CREATED_REQUESTER", requester)).isEqualTo(1);
	}

	@Test
	void inactiveOperatorIsSkipped() {
		User inactive = user("operator2", UserRole.OPERATOR);
		inactive.setActive(false);
		userRepository.save(inactive);

		created();

		assertThat(emails("TICKET_CREATED_OPERATOR", operator)).isEqualTo(1);
		assertThat(emails("TICKET_CREATED_OPERATOR", inactive)).isZero();
	}

	@Test
	void brokenTemplateDoesNotBreakRequest() {
		route();
		Long id = created();
		move(operator, id, TicketStatus.IN_PROGRESS, null, null);
		jdbc.update("UPDATE notification_template SET body = 'x {{bogus}}' WHERE code = 'TICKET_RESOLVED_REQUESTER'");

		move(operator, id, TicketStatus.RESOLVED, null, "Исправлено");

		assertThat(jdbc.queryForObject("SELECT status::text FROM ticket WHERE id = ?", String.class, id))
				.isEqualTo("RESOLVED");
		assertThat(rows("TICKET_RESOLVED_REQUESTER")).isZero();
	}

	/** Категория заявок маршрутизируется на группу с исполнителем. */
	private void route() {
		Long groupId = group("Поддержка");
		addToGroup(executor, groupId);
		linkCategory(CATEGORY_ID, groupId);
	}

	private Long created() {
		Long id = createTicket(requester).id();
		awaitNotifications();
		return id;
	}

	private TicketDto move(User actor, Long id, TicketStatus status, String comment, String resolution) {
		TicketDto ticket = moved(actor, id, status, comment, resolution);
		awaitNotifications();
		return ticket;
	}

	private void comment(User actor, Long id, boolean internal) {
		addComment(actor, id, "Комментарий", internal).expectStatus().is2xxSuccessful();
		awaitNotifications();
	}

	private void check(Instant instant) {
		mutableClock.set(instant);
		slaMonitoringService.check();
		awaitNotifications();
	}
}
