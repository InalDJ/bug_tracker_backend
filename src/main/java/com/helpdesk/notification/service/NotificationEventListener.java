package com.helpdesk.notification.service;

import com.helpdesk.common.event.CommentAddedEvent;
import com.helpdesk.common.event.SlaBreachedEvent;
import com.helpdesk.common.event.SlaDigestEvent;
import com.helpdesk.common.event.SlaWarningEvent;
import com.helpdesk.common.event.TicketAssignedEvent;
import com.helpdesk.common.event.TicketCreatedEvent;
import com.helpdesk.common.event.TicketEscalatedEvent;
import com.helpdesk.common.event.TicketStatusChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Принимает события после коммита в отдельном потоке. Транзакцию открывает сервис;
 * его ошибка только пишется в лог: основная транзакция уже закоммичена.
 */
@Component
public class NotificationEventListener {

	private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);

	private final NotificationService service;

	public NotificationEventListener(NotificationService service) {
		this.service = service;
	}

	@Async("notificationExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onTicketCreated(TicketCreatedEvent e) {
		handle(e, () -> service.ticketCreated(e));
	}

	@Async("notificationExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onTicketAssigned(TicketAssignedEvent e) {
		handle(e, () -> service.ticketAssigned(e));
	}

	@Async("notificationExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onStatusChanged(TicketStatusChangedEvent e) {
		handle(e, () -> service.statusChanged(e));
	}

	@Async("notificationExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onCommentAdded(CommentAddedEvent e) {
		handle(e, () -> service.commentAdded(e));
	}

	@Async("notificationExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onTicketEscalated(TicketEscalatedEvent e) {
		handle(e, () -> service.ticketEscalated(e));
	}

	@Async("notificationExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onSlaWarning(SlaWarningEvent e) {
		handle(e, () -> service.slaWarning(e));
	}

	@Async("notificationExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onSlaBreached(SlaBreachedEvent e) {
		handle(e, () -> service.slaBreached(e));
	}

	@Async("notificationExecutor")
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onSlaDigest(SlaDigestEvent e) {
		handle(e, () -> service.slaDigest(e));
	}

	private static void handle(Object e, Runnable action) {
		try {
			action.run();
		} catch (RuntimeException ex) {
			log.error("Не удалось создать уведомления: {}", e, ex);
		}
	}
}
