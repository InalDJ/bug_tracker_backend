package com.helpdesk.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class JsonBodySizeFilter extends OncePerRequestFilter {

	private static final long MAX_BYTES = 1_048_576;

	private final ProblemResponseWriter problemWriter;

	public JsonBodySizeFilter(ProblemResponseWriter problemWriter) {
		this.problemWriter = problemWriter;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		long length = request.getContentLengthLong();
		if (length > MAX_BYTES && isJson(request.getContentType())) {
			problemWriter.write(request, response, HttpStatus.valueOf(413), "MALFORMED_REQUEST",
					"Слишком большой запрос.");
			return;
		}
		if (length < 0 && isJson(request.getContentType())) {
			// Длина неизвестна (chunked): лимит проверяется при чтении тела
			chain.doFilter(new LimitedBodyRequest(request, MAX_BYTES), response);
			return;
		}
		chain.doFilter(request, response);
	}

	private boolean isJson(String contentType) {
		if (contentType == null) {
			return false;
		}
		try {
			MediaType type = MediaType.parseMediaType(contentType);
			String subtype = type.getSubtype().toLowerCase(Locale.ROOT);
			return "application".equalsIgnoreCase(type.getType())
					&& (subtype.equals("json") || subtype.endsWith("+json"));
		} catch (InvalidMediaTypeException e) {
			// Некорректный заголовок отклонит Spring MVC
			return false;
		}
	}
}
