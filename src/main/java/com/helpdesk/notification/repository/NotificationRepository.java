package com.helpdesk.notification.repository;

import com.helpdesk.notification.entity.Notification;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

	Page<Notification> findByUserId(Long userId, Pageable pageable);

	Page<Notification> findByUserIdAndReadAtIsNull(Long userId, Pageable pageable);

	long countByUserIdAndReadAtIsNull(Long userId);

	boolean existsByIdAndUserId(Long id, Long userId);

	@Modifying
	@Query("update Notification n set n.readAt = :now where n.id = :id and n.userId = :userId and n.readAt is null")
	int markRead(Long id, Long userId, Instant now);

	@Modifying
	@Query("update Notification n set n.readAt = :now where n.userId = :userId and n.readAt is null")
	int markAllRead(Long userId, Instant now);
}
