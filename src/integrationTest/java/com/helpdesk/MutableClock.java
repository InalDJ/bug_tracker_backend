package com.helpdesk;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/** Часы тестов: пока время не задано, идет системное (с точностью до микросекунды (как timestamptz)). */
public final class MutableClock extends Clock {

	private volatile Instant fixed;

	@Override
	public Instant instant() {
		Instant value = fixed;
		return value != null ? value : Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	@Override
	public ZoneId getZone() {
		return ZoneOffset.UTC;
	}

	@Override
	public Clock withZone(ZoneId zone) {
		return this;
	}

	public void set(Instant instant) {
		fixed = instant;
	}

	public void advance(Duration duration) {
		fixed = instant().plus(duration);
	}

	public void reset() {
		fixed = null;
	}
}
