package com.helpdesk.sla.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "calendar_exception")
@Getter
@Setter
@NoArgsConstructor
public class CalendarException {

	@Id
	@Column(name = "date")
	private LocalDate exceptionDate;

	@Column(name = "is_working")
	private boolean working;

	private LocalTime startTime;

	private LocalTime endTime;

	private LocalTime breakStart;

	private LocalTime breakEnd;

	private String description;
}
