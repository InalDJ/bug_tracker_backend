package com.helpdesk.notification.service;

import com.helpdesk.notification.entity.EmailStatus;
import com.helpdesk.notification.repository.EmailOutboxStore;
import com.helpdesk.notification.repository.EmailOutboxStore.OutboxMessage;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Отправка писем outbox с повторами; блокировки не держатся во время SMTP. */
@Component
public class EmailOutboxSender {

	private static final Logger log = LoggerFactory.getLogger(EmailOutboxSender.class);

	private static final int BATCH = 50;
	private static final Duration LEASE = Duration.ofMinutes(10);
	private static final int MAX_ATTEMPTS = 10;
	private static final long MAX_DELAY_MINUTES = 60;
	private static final int MAX_ERROR = 1000;

	private final EmailOutboxStore store;
	private final JavaMailSender mailSender;
	private final Clock clock;
	private final boolean enabled;
	private final String from;

	public EmailOutboxSender(EmailOutboxStore store, JavaMailSender mailSender, Clock clock,
			@Value("${app.mail.enabled}") boolean enabled, @Value("${app.mail.from}") String from) {
		this.store = store;
		this.mailSender = mailSender;
		this.clock = clock;
		this.enabled = enabled;
		this.from = from;
	}

	@Scheduled(fixedDelay = 15, timeUnit = TimeUnit.SECONDS)
	public void sendDue() {
		if (!enabled) {
			return;
		}
		Instant now = clock.instant();
		List<OutboxMessage> messages = store.claimDue(now, BATCH, now.plus(LEASE));
		for (int i = 0; i < messages.size(); i++) {
			OutboxMessage message = messages.get(i);
			try {
				send(message);
			} catch (Exception ex) {
				failed(message, ex);
				// после первой ошибки остальные письма пачки возвращаются без попытки
				store.release(messages.subList(i + 1, messages.size()).stream().map(OutboxMessage::id).toList(),
						clock.instant());
				return;
			}
			store.markSent(message.id(), clock.instant());
		}
	}

	private void send(OutboxMessage message) throws MessagingException {
		MimeMessage mime = mailSender.createMimeMessage();
		MimeMessageHelper helper = new MimeMessageHelper(mime, false, "UTF-8");
		helper.setFrom(from);
		helper.setTo(message.recipientEmail());
		helper.setSubject(message.subject());
		helper.setText(message.body(), false);
		mailSender.send(mime);
	}

	private void failed(OutboxMessage message, Exception ex) {
		int attempts = message.attempts() + 1;
		long delay = Math.min(1L << Math.min(attempts, 30), MAX_DELAY_MINUTES);
		String error = ex.getMessage() == null ? ex.getClass().getName() : ex.getMessage();
		store.markFailed(message.id(), attempts, attempts >= MAX_ATTEMPTS ? EmailStatus.FAILED : EmailStatus.PENDING,
				TemplateRenderer.truncate(error, MAX_ERROR), clock.instant().plus(Duration.ofMinutes(delay)));
		log.warn("Не удалось отправить письмо {} (попытка {})", message.id(), attempts, ex);
	}
}
