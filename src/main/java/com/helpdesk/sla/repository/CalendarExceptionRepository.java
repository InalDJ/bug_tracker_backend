package com.helpdesk.sla.repository;

import com.helpdesk.sla.entity.CalendarException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CalendarExceptionRepository extends JpaRepository<CalendarException, LocalDate> {

	List<CalendarException> findByExceptionDateBetweenOrderByExceptionDateAsc(LocalDate from, LocalDate to);
}
