package com.helpdesk.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.auth.dto.LoginRequest;
import com.helpdesk.common.config.DemoDataFlywayCustomizer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class DemoDataIT extends IntegrationTestBase {

	@Autowired
	private ApplicationContext context;

	@BeforeEach
	void loadDemoData() {
		ResourceDatabasePopulator demo = new ResourceDatabasePopulator(
				new ClassPathResource("db/demo/V1000__demo_data.sql"));
		demo.setSqlScriptEncoding("UTF-8");
		demo.execute(jdbc.getDataSource());
	}

	@Test
	void usersAndGroups() {
		assertThat(count("SELECT count(DISTINCT role) FROM users")).isEqualTo(5);
		assertThat(jdbc.queryForList("SELECT name FROM executor_group", String.class))
				.containsExactlyInAnyOrder("Сеть", "Рабочие станции", "Лицензионное ПО");
	}

	@Test
	void ticketsWithHistory() {
		assertThat(count("SELECT count(*) FROM ticket")).isEqualTo(30);
		assertThat(jdbc.queryForList(
				"SELECT status::text || ':' || count(*) FROM ticket GROUP BY status ORDER BY status", String.class))
				.containsExactly("NEW:6", "IN_PROGRESS:8", "AWAITING_REQUESTER:3", "RESOLVED:4", "CLOSED:7",
						"CANCELLED:2");
		assertThat(count("SELECT count(*) FROM ticket t WHERE t.status <> 'NEW' "
				+ "AND NOT EXISTS (SELECT 1 FROM ticket_status_history h WHERE h.ticket_id = t.id)")).isZero();
	}

	@Test
	void demoAccountCanLogin() {
		client.post().uri("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.body(new LoginRequest("user", "Demo2026"))
				.exchange().expectStatus().isOk();
	}

	@Test
	void customizerIsAbsentOutsideDevProfile() {
		assertThat(context.getBeansOfType(DemoDataFlywayCustomizer.class)).isEmpty();
	}

	@Test
	void flywayAppliesDemoAndValidatesWhenSwitchedOff() {
		Flyway on = Flyway.configure()
				.dataSource(jdbc.getDataSource())
				.schemas("demo_check")
				.locations("classpath:db/migration", DemoDataFlywayCustomizer.DEMO_LOCATION)
				.cleanDisabled(false)
				.load();
		try {
			on.clean();
			on.migrate();
			assertThat(on.info().current().getVersion().getVersion()).isEqualTo("1000");
			assertThat(count("SELECT count(*) FROM demo_check.ticket")).isEqualTo(30);
			assertThat(Flyway.configure()
					.dataSource(jdbc.getDataSource())
					.schemas("demo_check")
					.locations("classpath:db/migration")
					.load()
					.validateWithResult().validationSuccessful).isTrue();
		}
		finally {
			on.clean();
		}
	}

	private int count(String sql) {
		return jdbc.queryForObject(sql, Integer.class);
	}
}
