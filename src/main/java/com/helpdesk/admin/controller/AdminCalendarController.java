package com.helpdesk.admin.controller;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.sla.dto.CalendarExceptionDto;
import com.helpdesk.sla.dto.WorkScheduleDto;
import com.helpdesk.sla.service.CalendarService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/calendar")
@SecurityRequirement(name = "bearerAuth")
public class AdminCalendarController {

	private final CalendarService calendarService;

	public AdminCalendarController(CalendarService calendarService) {
		this.calendarService = calendarService;
	}

	@GetMapping("/schedule")
	public WorkScheduleDto schedule() {
		return calendarService.schedule();
	}

	@PutMapping("/schedule")
	public WorkScheduleDto updateSchedule(@AuthenticationPrincipal AuthUser actor, @RequestBody WorkScheduleDto dto) {
		return calendarService.updateSchedule(actor, dto);
	}

	@GetMapping("/exceptions")
	public List<CalendarExceptionDto> exceptions(@RequestParam(name = "year", required = false) String year) {
		if (year != null && !year.matches("^\\d{4}$")) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Неверное значение параметра year.");
		}
		return calendarService.exceptions(year == null ? null : Integer.valueOf(year));
	}

	@PutMapping("/exceptions/{date}")
	public CalendarExceptionDto putException(@AuthenticationPrincipal AuthUser actor, @PathVariable("date") String date,
			@RequestBody CalendarExceptionDto dto) {
		return calendarService.putException(actor, date, dto);
	}

	@DeleteMapping("/exceptions/{date}")
	public ResponseEntity<Void> deleteException(@AuthenticationPrincipal AuthUser actor,
			@PathVariable("date") String date) {
		calendarService.deleteException(actor, date);
		return ResponseEntity.noContent().build();
	}
}
