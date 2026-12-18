package com.helpdesk.common.exception;

import java.util.List;
import org.springframework.http.HttpStatus;

public final class Problems {

	private Problems() {
	}

	public static ApiException validation(List<ApiFieldError> errors) {
		return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Проверьте введенные данные.", errors);
	}

	public static ApiException field(HttpStatus status, String code, String detail, String field, String message) {
		return new ApiException(status, code, detail, List.of(new ApiFieldError(field, message)));
	}

	public static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Ресурс не найден.");
	}
}
