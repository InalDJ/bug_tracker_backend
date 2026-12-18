package com.helpdesk.ticket.repository;

import com.helpdesk.ticket.entity.TicketEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketEventRepository extends JpaRepository<TicketEvent, Long> {

	List<TicketEvent> findByTicketIdOrderByCreatedAtAscIdAsc(Long ticketId);
}
