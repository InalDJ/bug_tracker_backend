package com.helpdesk.sla.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "work_schedule")
@Getter
@Setter
@NoArgsConstructor
public class WorkScheduleDay {

	@Id
	@Column(name = "day_of_week")
	private short dayOfWeek;

	@Column(name = "is_working")
	private boolean working;

	private LocalTime startTime;

	private LocalTime endTime;

	private LocalTime breakStart;

	private LocalTime breakEnd;
}
