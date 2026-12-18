package com.helpdesk.attachment;

import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.ticket.dto.TicketDto;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * Маленькие лимиты: тело целиком помещается в буферы сокета, и Jetty не обрывает соединение во время отправки.
 * Проверяемый путь (лимит Jetty -> MaxUploadSizeExceededException -> 413) тот же, что и при 10 МБ.
 */
@TestPropertySource(properties = {
		"spring.servlet.multipart.max-file-size=1KB",
		"spring.servlet.multipart.max-request-size=3KB"})
class AttachmentSizeLimitIT extends TicketTestBase {

	@Test
	void tooLargeFileIsRejected() {
		expectTooLarge(1, 2000);
	}

	@Test
	void tooLargeRequestIsRejected() {
		expectTooLarge(3, 1000);
	}

	private void expectTooLarge(int count, int size) {
		TicketDto ticket = createTicket(requester);
		MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
		for (int i = 0; i < count; i++) {
			body.add("files", AttachmentMultipart.file(i + ".txt", new byte[size], MediaType.TEXT_PLAIN));
		}

		client.post().uri("/api/tickets/" + ticket.id() + "/attachments")
				.header(HttpHeaders.AUTHORIZATION, bearer(requester))
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.body(body)
				.exchange()
				.expectStatus().isEqualTo(413)
				.expectBody()
				.jsonPath("$.code").isEqualTo("ATTACHMENT_TOO_LARGE");
	}
}
