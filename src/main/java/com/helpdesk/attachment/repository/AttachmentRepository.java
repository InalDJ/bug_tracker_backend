package com.helpdesk.attachment.repository;

import com.helpdesk.attachment.entity.Attachment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttachmentRepository extends JpaRepository<Attachment, Long> {

	List<Attachment> findByTicketIdOrderByCreatedAtAscIdAsc(Long ticketId);
}
