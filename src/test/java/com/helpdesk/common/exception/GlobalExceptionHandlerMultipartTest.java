package com.helpdesk.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

class GlobalExceptionHandlerMultipartTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	@Test
	void sizeLimitIsPayloadTooLarge() throws Exception {
		ResponseEntity<Object> response = handler.handleException(new MaxUploadSizeExceededException(1),
				new ServletWebRequest(new MockHttpServletRequest()));

		assertThat(response.getStatusCode().value()).isEqualTo(413);
		assertThat(((ProblemDetail) response.getBody()).getProperties()).containsEntry("code", "ATTACHMENT_TOO_LARGE");
	}

	@Test
	void brokenMultipartIsMalformed() {
		ResponseEntity<ProblemDetail> response = handler.handleMultipart(new MultipartException("x"),
				new MockHttpServletRequest());

		assertThat(response.getStatusCode().value()).isEqualTo(400);
		assertThat(response.getBody().getProperties()).containsEntry("code", "MALFORMED_REQUEST");
	}
}
