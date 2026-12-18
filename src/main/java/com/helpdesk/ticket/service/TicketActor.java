package com.helpdesk.ticket.service;

import com.helpdesk.user.entity.UserRole;
import java.util.Set;

public record TicketActor(Long id, UserRole role, Set<Long> groupIds) {
}
