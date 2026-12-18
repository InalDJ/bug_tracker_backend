package com.helpdesk.ticket.repository;

import com.helpdesk.ticket.entity.TicketComment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketCommentRepository extends JpaRepository<TicketComment, Long> {

	List<TicketComment> findByTicketIdOrderByCreatedAtAscIdAsc(Long ticketId);
}
