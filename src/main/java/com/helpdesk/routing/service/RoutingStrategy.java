package com.helpdesk.routing.service;

import com.helpdesk.ticket.entity.Ticket;
import java.util.Optional;

public interface RoutingStrategy {

	Optional<RoutingResult> findAssignee(Ticket ticket);
}
