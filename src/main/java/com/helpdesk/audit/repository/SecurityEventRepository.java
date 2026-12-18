package com.helpdesk.audit.repository;

import com.helpdesk.audit.entity.SecurityEvent;
import com.helpdesk.audit.entity.SecurityEventType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SecurityEventRepository extends JpaRepository<SecurityEvent, Long>, JpaSpecificationExecutor<SecurityEvent> {

	@Query("select e.createdAt from SecurityEvent e where e.type = :type and lower(e.username) = lower(:username) and e.createdAt > :since order by e.createdAt")
	List<Instant> findCreatedAtSince(SecurityEventType type, String username, Instant since);

	@Query(value = "SELECT pg_try_advisory_xact_lock(hashtext(lower(:username)))", nativeQuery = true)
	Boolean tryLockUsername(String username);

	@Modifying
	@Query("delete from SecurityEvent e where e.createdAt < :before")
	int deleteOlderThan(Instant before);
}
