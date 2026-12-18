package com.helpdesk.common.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** [Решение] Ф9: демо-данные включаются только в профиле dev при app.demo-data=true. */
@Configuration
@Profile("dev")
@ConditionalOnProperty(name = "app.demo-data", havingValue = "true")
public class DemoDataConfig {

	@Bean
	public DemoDataFlywayCustomizer demoDataFlywayCustomizer(FlywayProperties properties) {
		return new DemoDataFlywayCustomizer(properties.getLocations());
	}
}
