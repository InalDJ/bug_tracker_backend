package com.helpdesk.notification.repository;

import com.helpdesk.notification.entity.EmailStatus;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Операции отправки outbox. Без общей транзакции: каждый оператор атомарен сам. */
@Repository
public class EmailOutboxStore {

	public record OutboxMessage(long id, String recipientEmail, String subject, String body, int attempts) {
	}

	private static final String CLAIM = """
			WITH due AS (
			    SELECT id FROM email_outbox
			    WHERE status = 'PENDING' AND next_attempt_at <= ?
			    ORDER BY next_attempt_at, id
			    LIMIT ?
			    FOR UPDATE SKIP LOCKED
			)
			UPDATE email_outbox o SET next_attempt_at = ?
			FROM due
			WHERE o.id = due.id
			RETURNING o.id, o.recipient_email, o.subject, o.body, o.attempts
			""";

	private final JdbcTemplate jdbc;

	public EmailOutboxStore(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** Захватывает пачку писем с арендой до leaseUntil; результат упорядочен по id. */
	public List<OutboxMessage> claimDue(Instant now, int limit, Instant leaseUntil) {
		List<OutboxMessage> claimed = new ArrayList<>(jdbc.query(CLAIM,
				(rs, rowNum) -> new OutboxMessage(rs.getLong("id"), rs.getString("recipient_email"),
						rs.getString("subject"), rs.getString("body"), rs.getInt("attempts")),
				utc(now), limit, utc(leaseUntil)));
		claimed.sort(Comparator.comparingLong(OutboxMessage::id));
		return claimed;
	}

	public void markSent(long id, Instant now) {
		jdbc.update("UPDATE email_outbox SET status = 'SENT', sent_at = ?, attempts = attempts + 1"
				+ " WHERE id = ? AND status = 'PENDING'", utc(now), id);
	}

	public void markFailed(long id, int attempts, EmailStatus status, String error, Instant nextAttemptAt) {
		jdbc.update("UPDATE email_outbox SET attempts = ?, status = ?, last_error = ?, next_attempt_at = ?"
				+ " WHERE id = ? AND status = 'PENDING'", attempts, status.name(), error, utc(nextAttemptAt), id);
	}

	/** Возвращает захваченные, но не отправлявшиеся письма. */
	public void release(Collection<Long> ids, Instant now) {
		if (ids.isEmpty()) {
			return;
		}
		List<Object> args = new ArrayList<>();
		args.add(utc(now));
		args.addAll(ids);
		jdbc.update("UPDATE email_outbox SET next_attempt_at = ? WHERE id IN ("
				+ String.join(", ", Collections.nCopies(ids.size(), "?")) + ") AND status = 'PENDING'",
				args.toArray());
	}

	private static OffsetDateTime utc(Instant instant) {
		return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
	}
}
