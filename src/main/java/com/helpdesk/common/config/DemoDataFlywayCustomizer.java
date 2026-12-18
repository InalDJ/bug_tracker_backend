package com.helpdesk.common.config;

import java.util.List;
import java.util.stream.Stream;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;

/** Добавляет каталог демо-данных к locations Flyway. */
public class DemoDataFlywayCustomizer implements FlywayConfigurationCustomizer {

	public static final String DEMO_LOCATION = "classpath:db/demo";

	private static final Logger log = LoggerFactory.getLogger(DemoDataFlywayCustomizer.class);

	private final List<String> baseLocations;

	public DemoDataFlywayCustomizer(List<String> baseLocations) {
		this.baseLocations = List.copyOf(baseLocations);
	}

	public List<String> locations() {
		return Stream.concat(baseLocations.stream(), Stream.of(DEMO_LOCATION)).distinct().toList();
	}

	@Override
	public void customize(FluentConfiguration configuration) {
		configuration.locations(locations().toArray(String[]::new));
		log.info("Демо-данные включены: {}", DEMO_LOCATION);
	}
}
