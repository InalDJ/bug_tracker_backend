package com.helpdesk.ticket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "ticket")
// UPDATE пишет только измененные колонки: сохранение заявки не затирает отметки SLA, поставленные заданием
@DynamicUpdate
@Getter
@Setter
@NoArgsConstructor
public class Ticket {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String number;

	private String title;

	private String description;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "status", nullable = false, columnDefinition = "ticket_status")
	private TicketStatus status;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "priority", nullable = false, columnDefinition = "ticket_priority")
	private TicketPriority priority;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "impact", columnDefinition = "impact_level")
	private ImpactLevel impact;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "urgency", columnDefinition = "impact_level")
	private ImpactLevel urgency;

	private Long requesterId;

	private Long assigneeId;

	@Column(name = "assigned_group_id")
	private Long groupId;

	private Long categoryId;

	private String resolution;

	private Instant createdAt;

	private Instant updatedAt;

	private Instant firstResponseAt;

	private Instant resolvedAt;

	private Instant closedAt;

	private Instant autoCloseAt;

	private Instant responseDueAt;

	private Instant responseWarningAt;

	private Instant resolutionDueAt;

	private Instant resolutionWarningAt;

	private Instant responseWarnedAt;

	private Instant resolutionWarnedAt;

	private Instant responseBreachedAt;

	private Instant resolutionBreachedAt;

	private Short rating;

	private String ratingComment;

	private Instant ratedAt;

	@Version
	private long version;
}
