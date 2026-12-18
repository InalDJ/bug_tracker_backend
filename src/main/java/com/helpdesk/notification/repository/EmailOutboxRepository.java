package com.helpdesk.notification.repository;

import com.helpdesk.notification.entity.EmailOutbox;
import com.helpdesk.notification.entity.EmailStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, Long> {

	Page<EmailOutbox> findByStatus(EmailStatus status, Pageable pageable);
}
