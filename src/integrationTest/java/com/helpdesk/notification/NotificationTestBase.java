package com.helpdesk.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.notification.service.EmailOutboxSender;
import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.user.entity.User;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;

public abstract class NotificationTestBase extends TicketTestBase {

	/** Порт 3025 задан в application-test.yml. */
	@RegisterExtension
	static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP);

	@Autowired
	protected EmailOutboxSender outboxSender;

	/** Отправляет готовые письма и ждет, пока всего получено expected. */
	protected void sendAll(int expected) {
		outboxSender.sendDue();
		assertThat(greenMail.waitForIncomingEmail(5000, expected)).isTrue();
		assertThat(greenMail.getReceivedMessages()).hasSize(expected);
	}

	/** Текст письма получателю (тема и тело через перевод строки). */
	protected String mailTo(User user) throws MessagingException, IOException {
		for (MimeMessage message : greenMail.getReceivedMessages()) {
			if (message.getRecipients(Message.RecipientType.TO)[0].toString().equals(user.getEmail())) {
				return message.getSubject() + "\n" + message.getContent();
			}
		}
		throw new AssertionError("Нет письма для " + user.getEmail());
	}

	protected int emails(String code, User user) {
		return jdbc.queryForObject("SELECT count(*) FROM email_outbox WHERE template_code = ? AND recipient_user_id = ?",
				Integer.class, code, user.getId());
	}

	protected int inApp(String code, User user) {
		return jdbc.queryForObject("SELECT count(*) FROM notification WHERE type = ? AND user_id = ?", Integer.class,
				code, user.getId());
	}

	/** Всего писем и in-app уведомлений по шаблону. */
	protected int rows(String code) {
		return jdbc.queryForObject("SELECT (SELECT count(*) FROM email_outbox WHERE template_code = ?)"
				+ " + (SELECT count(*) FROM notification WHERE type = ?)", Integer.class, code, code);
	}

	protected int allRows() {
		return jdbc.queryForObject(
				"SELECT (SELECT count(*) FROM email_outbox) + (SELECT count(*) FROM notification)", Integer.class);
	}

	protected void clearNotifications() {
		awaitNotifications();
		jdbc.update("DELETE FROM email_outbox");
		jdbc.update("DELETE FROM notification");
	}
}
