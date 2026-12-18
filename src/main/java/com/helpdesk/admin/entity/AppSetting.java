package com.helpdesk.admin.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "app_setting")
@Getter
@Setter
@NoArgsConstructor
public class AppSetting {

	// Не называть key: в JPQL это зарезервированное слово
	@Id
	@Column(name = "key")
	private String settingKey;

	private String value;

	private Instant updatedAt;

	@Column(name = "updated_by")
	private Long updatedBy;
}
