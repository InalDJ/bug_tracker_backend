package com.helpdesk.common.event;

import java.time.Instant;

/** Только публичные комментарии. */
public record CommentAddedEvent(Long ticketId, Long actorId, String body, Instant occurredAt) {
}
