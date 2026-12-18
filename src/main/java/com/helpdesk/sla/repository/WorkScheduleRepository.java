package com.helpdesk.sla.repository;

import com.helpdesk.sla.entity.WorkScheduleDay;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkScheduleRepository extends JpaRepository<WorkScheduleDay, Short> {
}
