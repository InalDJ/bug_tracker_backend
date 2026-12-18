package com.helpdesk.common.exception;

import com.helpdesk.common.web.RequestIdFilter;
import java.net.URI;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

public final class ProblemDetails {

	private ProblemDetails() {
	}

	public static ProblemDetail create(HttpStatusCode status, String code, String detail, List<ApiFieldError> errors,
			String requestUri) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setInstance(URI.create(requestUri));
		problem.setProperty("code", code);
		problem.setProperty("traceId", MDC.get(RequestIdFilter.MDC_KEY));
		if (!errors.isEmpty()) {
			problem.setProperty("errors", errors);
		}
		return problem;
	}
}
