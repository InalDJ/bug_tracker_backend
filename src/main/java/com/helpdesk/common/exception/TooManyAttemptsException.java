package com.helpdesk.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class TooManyAttemptsException extends ApiException {

	private final long retryAfterSeconds;

	public TooManyAttemptsException(long retryAfterSeconds) {
		super(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Слишком много попыток входа. Повторите позже.");
		this.retryAfterSeconds = retryAfterSeconds;
	}
}
