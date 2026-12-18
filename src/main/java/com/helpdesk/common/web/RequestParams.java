package com.helpdesk.common.web;

import com.helpdesk.common.exception.ApiException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

public final class RequestParams {

	private static final Pattern ISO_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

	private RequestParams() {
	}

	public static Boolean strictBoolean(String name, String value) {
		if (value == null) {
			return null;
		}
		return switch (value) {
			case "true" -> Boolean.TRUE;
			case "false" -> Boolean.FALSE;
			default -> throw malformed(name);
		};
	}

	public static LocalDate isoDate(String name, String value) {
		if (value == null) {
			return null;
		}
		if (!ISO_DATE.matcher(value).matches()) {
			throw malformed(name);
		}
		try {
			return LocalDate.parse(value);
		} catch (DateTimeParseException e) {
			throw malformed(name);
		}
	}

	private static ApiException malformed(String name) {
		return new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
				"Неверное значение параметра " + name + ".");
	}
}
