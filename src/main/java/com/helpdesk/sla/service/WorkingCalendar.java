package com.helpdesk.sla.service;

import java.time.LocalDate;
import java.util.List;

public interface WorkingCalendar {

	List<WorkInterval> intervalsFor(LocalDate date);
}
