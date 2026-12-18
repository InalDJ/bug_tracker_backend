package com.helpdesk.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class DemoDataConfigTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(DemoDataConfig.class)
			.withBean(FlywayProperties.class);

	@Test
	void enabledInDevProfileWithDemoData() {
		runner.withPropertyValues("spring.profiles.active=dev", "app.demo-data=true")
				.run(context -> assertThat(context).hasSingleBean(DemoDataFlywayCustomizer.class));
	}

	@Test
	void disabledInDevProfileWhenSwitchedOff() {
		runner.withPropertyValues("spring.profiles.active=dev", "app.demo-data=false")
				.run(context -> assertThat(context).doesNotHaveBean(DemoDataFlywayCustomizer.class));
	}

	@Test
	void disabledInDevProfileWithoutProperty() {
		runner.withPropertyValues("spring.profiles.active=dev")
				.run(context -> assertThat(context).doesNotHaveBean(DemoDataFlywayCustomizer.class));
	}

	@Test
	void disabledInTestProfile() {
		runner.withPropertyValues("spring.profiles.active=test", "app.demo-data=true")
				.run(context -> assertThat(context).doesNotHaveBean(DemoDataFlywayCustomizer.class));
	}
}
