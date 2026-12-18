package com.helpdesk.sla.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;

public record WorkDayDto(Integer dayOfWeek, Boolean working,
		@JsonFormat(pattern = "HH:mm") LocalTime startTime,
		@JsonFormat(pattern = "HH:mm") LocalTime endTime,
		@JsonFormat(pattern = "HH:mm") LocalTime breakStart,
		@JsonFormat(pattern = "HH:mm") LocalTime breakEnd) {
}
