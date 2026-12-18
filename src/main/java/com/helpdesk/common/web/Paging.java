package com.helpdesk.common.web;

import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

public final class Paging {

	private static final Pattern NUMBER = Pattern.compile("^\\d{1,9}$");
	private static final int DEFAULT_SIZE = 20;
	private static final int MAX_SIZE = 100;

	private Paging() {
	}

	public static PageRequest of(String page, String size, Sort sort) {
		int p = page(page);
		int s = size(size);
		// смещение выборки не помещается в int
		if ((long) p * s > Integer.MAX_VALUE) {
			throw invalidPage();
		}
		return PageRequest.of(p, s, sort);
	}

	private static int page(String value) {
		if (value == null) {
			return 0;
		}
		if (!NUMBER.matcher(value).matches()) {
			throw invalidPage();
		}
		return Integer.parseInt(value);
	}

	private static ApiException invalidPage() {
		return new ApiException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "Неверное значение параметра page.");
	}

	private static int size(String value) {
		if (value == null) {
			return DEFAULT_SIZE;
		}
		int size = NUMBER.matcher(value).matches() ? Integer.parseInt(value) : 0;
		if (size < 1 || size > MAX_SIZE) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Проверьте введенные данные.",
					List.of(new ApiFieldError("size", "От 1 до 100")));
		}
		return size;
	}
}
