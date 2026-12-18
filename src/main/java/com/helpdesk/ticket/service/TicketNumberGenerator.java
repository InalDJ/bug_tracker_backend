package com.helpdesk.ticket.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class TicketNumberGenerator {

	private static final String NEXT_VALUE = """
			INSERT INTO ticket_number_counter (day, last_value) VALUES (?, 1)
			ON CONFLICT (day) DO UPDATE SET last_value = ticket_number_counter.last_value + 1
			RETURNING last_value
			""";

	private final JdbcTemplate jdbc;
	private final ZoneId zone;

	public TicketNumberGenerator(JdbcTemplate jdbc, @Value("${app.timezone}") ZoneId zone) {
		this.jdbc = jdbc;
		this.zone = zone;
	}

	/** Вызывается только внутри транзакции создания заявки. */
	public String next(Instant now) {
		LocalDate day = LocalDate.ofInstant(now, zone);
		return format(day, jdbc.queryForObject(NEXT_VALUE, Integer.class, day));
	}

	static String format(LocalDate day, int value) {
		return day.format(DateTimeFormatter.BASIC_ISO_DATE) + "-" + String.format(Locale.ROOT, "%04d", value);
	}
}
