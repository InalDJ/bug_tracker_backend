package com.helpdesk.routing.repository;

import java.time.Instant;

public record RoutingCandidate(long id, String fullName, Instant lastAssignedAt, long groupId) {
}
