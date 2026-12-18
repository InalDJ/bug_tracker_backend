package com.helpdesk.common.config;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.auth.security.JwtAuthenticationFilter;
import com.helpdesk.auth.security.PasswordChangeRequiredFilter;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.common.web.ProblemResponseWriter;
import com.helpdesk.user.repository.UserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

	private static final String[] NOT_ANALYST = {"REQUESTER", "OPERATOR", "EXECUTOR", "ADMIN"};
	private static final String[] STAFF = {"OPERATOR", "EXECUTOR", "ADMIN"};

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
			UserRepository userRepository, SecurityEventService securityEventService,
			ProblemResponseWriter problemWriter) throws Exception {
		http.csrf(c -> c.disable()).httpBasic(b -> b.disable()).formLogin(f -> f.disable()).logout(l -> l.disable())
				.requestCache(r -> r.disable())
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(e -> e
						.authenticationEntryPoint((req, res, ex) -> problemWriter.write(req, res,
								HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Требуется вход в систему."))
						.accessDeniedHandler((req, res, ex) -> {
							Authentication a = SecurityContextHolder.getContext().getAuthentication();
							Long userId = a != null && a.getPrincipal() instanceof AuthUser u ? u.id() : null;
							securityEventService.record(SecurityEventType.ACCESS_DENIED,
									a != null ? a.getName() : null, userId, "Недостаточно прав");
							problemWriter.write(req, res, HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав.");
						}))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
						.requestMatchers("/api/admin/**").hasRole("ADMIN")
						.requestMatchers("/api/reports/**").hasAnyRole("ANALYST", "ADMIN")
						.requestMatchers(HttpMethod.POST, "/api/tickets/{id:\\d+}/escalate").hasRole("ADMIN")
						.requestMatchers("/api/tickets/**", "/api/attachments/**").hasAnyRole(NOT_ANALYST)
						.requestMatchers("/api/groups", "/api/users").hasAnyRole(STAFF)
						.requestMatchers("/api/priority-matrix").hasAnyRole("OPERATOR", "ADMIN")
						.requestMatchers("/api/categories", "/api/notifications/**").hasAnyRole(NOT_ANALYST)
						.requestMatchers("/api/**").authenticated()
						.requestMatchers("/actuator/health", "/error").permitAll()
						.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**")
						.permitAll()
						.anyRequest().denyAll())
				.addFilterBefore(
						new JwtAuthenticationFilter(jwtService, userRepository, securityEventService, problemWriter),
						UsernamePasswordAuthenticationFilter.class)
				.addFilterAfter(new PasswordChangeRequiredFilter(problemWriter), AuthorizationFilter.class);
		return http.build();
	}
}
