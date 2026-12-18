package com.helpdesk.support;

import com.helpdesk.auth.service.JwtService;
import com.helpdesk.common.config.SecurityConfig;
import com.helpdesk.common.web.ProblemResponseWriter;
import java.time.Clock;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@TestConfiguration
@Import({SecurityConfig.class, ProblemResponseWriter.class})
public class WebSliceTestConfig {

	public static final String TEST_SECRET = "test-secret-0123456789-0123456789";

	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}

	@Bean
	public JwtService jwtService(Clock clock) {
		return new JwtService(TEST_SECRET, 3_600_000, clock);
	}
}
