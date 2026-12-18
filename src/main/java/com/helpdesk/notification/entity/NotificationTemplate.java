package com.helpdesk.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "notification_template")
@Getter
@Setter
@NoArgsConstructor
public class NotificationTemplate {

	@Id
	private String code;

	private String name;

	private String subject;

	private String body;

	@Column(name = "is_enabled")
	private boolean enabled;

	private Instant updatedAt;

	private Long updatedBy;
}
