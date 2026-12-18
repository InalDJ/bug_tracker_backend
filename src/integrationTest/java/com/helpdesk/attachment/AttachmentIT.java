package com.helpdesk.attachment;

import static org.assertj.core.api.Assertions.assertThat;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.attachment.entity.Attachment;
import com.helpdesk.attachment.repository.AttachmentRepository;
import com.helpdesk.attachment.service.FileStorage;
import com.helpdesk.ticket.TicketTestBase;
import com.helpdesk.ticket.dto.CommentDto;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

class AttachmentIT extends TicketTestBase {

	private static final byte[] TEXT = "содержимое".getBytes(StandardCharsets.UTF_8);
	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};

	@Autowired
	private AttachmentRepository attachmentRepository;

	@Autowired
	private FileStorage storage;

	@Test
	void requesterUploadsFiles() throws IOException, NoSuchAlgorithmException {
		TicketDto ticket = createTicket(requester);

		List<AttachmentDto> result = uploaded(requester, ticket.id(), null, new Part("a.txt", TEXT),
				new Part("b.png", PNG));

		assertThat(result).extracting(AttachmentDto::fileName).containsExactly("a.txt", "b.png");
		assertThat(result).extracting(AttachmentDto::contentType).containsExactly("text/plain", "image/png");
		assertThat(result).extracting(AttachmentDto::sizeBytes)
				.containsExactly((long) TEXT.length, (long) PNG.length);
		assertThat(result).allSatisfy(dto -> {
			assertThat(dto.canDelete()).isTrue();
			assertThat(dto.internal()).isFalse();
		});
		for (AttachmentDto dto : result) {
			Attachment a = attachmentRepository.findById(dto.id()).orElseThrow();
			byte[] stored = Files.readAllBytes(storage.path(a.getStorageKey(), a.getCreatedAt()));
			assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(stored)))
					.isEqualTo(a.getSha256());
		}
	}

	@Test
	void cyrillicNameIsKept() {
		TicketDto ticket = createTicket(requester);

		assertThat(uploaded(requester, ticket.id(), null, new Part("отчет.txt", TEXT)))
				.extracting(AttachmentDto::fileName).containsExactly("отчет.txt");
	}

	@Test
	void fileCountIsValidated() {
		TicketDto ticket = createTicket(requester);
		Part[] six = Collections.nCopies(6, new Part("a.txt", TEXT)).toArray(Part[]::new);

		upload(requester, ticket.id(), null, six).expectStatus().isBadRequest().expectBody()
				.jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
				.jsonPath("$.errors[0].field").isEqualTo("files");
		upload(requester, ticket.id(), "1").expectStatus().isBadRequest().expectBody()
				.jsonPath("$.errors[0].field").isEqualTo("files");
	}

	@Test
	void jsonBodyIsMalformed() {
		TicketDto ticket = createTicket(requester);

		post(requester, "/api/tickets/" + ticket.id() + "/attachments", Collections.emptyMap())
				.expectStatus().isBadRequest().expectBody()
				.jsonPath("$.code").isEqualTo("MALFORMED_REQUEST");
	}

	@Test
	void typeAndEmptyFileAreRejected() {
		TicketDto ticket = createTicket(requester);

		upload(requester, ticket.id(), null, new Part("a.exe", TEXT)).expectStatus().isEqualTo(415).expectBody()
				.jsonPath("$.code").isEqualTo("ATTACHMENT_TYPE_NOT_ALLOWED");
		upload(requester, ticket.id(), null, new Part("a.txt", new byte[0])).expectStatus().isBadRequest()
				.expectBody()
				.jsonPath("$.errors[0].field").isEqualTo("files");
	}

	@Test
	void foreignOrMalformedCommentIsRejected() {
		TicketDto ticket = createTicket(requester);
		TicketDto other = createTicket(requester);
		CommentDto foreign = comment(operator, other.id(), false);

		for (String commentId : List.of(String.valueOf(foreign.id()), "abc")) {
			upload(requester, ticket.id(), commentId, new Part("a.txt", TEXT)).expectStatus().isBadRequest()
					.expectBody()
					.jsonPath("$.errors[0].field").isEqualTo("commentId");
		}
	}

	@Test
	void commentOfAnotherAuthorIsRejected() {
		TicketDto ticket = createTicket(requester);
		CommentDto reply = comment(operator, ticket.id(), false);

		upload(requester, ticket.id(), String.valueOf(reply.id()), new Part("a.txt", TEXT))
				.expectStatus().isBadRequest().expectBody()
				.jsonPath("$.errors[0].field").isEqualTo("commentId");
	}

	@Test
	void accessAndStateAreChecked() {
		TicketDto ticket = createTicket(requester);
		User stranger = user("stranger", UserRole.REQUESTER);

		upload(stranger, ticket.id(), null, new Part("a.txt", TEXT)).expectStatus().isForbidden();
		upload(requester, 999_999L, null, new Part("a.txt", TEXT)).expectStatus().isNotFound();
		cancel(ticket.id());
		upload(requester, ticket.id(), null, new Part("a.txt", TEXT)).expectStatus().isEqualTo(422).expectBody()
				.jsonPath("$.code").isEqualTo("TICKET_CLOSED");
	}

	@Test
	void internalAttachmentIsHiddenFromRequester() {
		TicketDto ticket = createTicket(requester);
		CommentDto internal = comment(operator, ticket.id(), true);

		AttachmentDto dto = uploaded(operator, ticket.id(), String.valueOf(internal.id()),
				new Part("a.txt", TEXT)).get(0);

		assertThat(dto.internal()).isTrue();
		assertThat(list(requester, ticket.id())).isEmpty();
		get(requester, content(dto.id())).expectStatus().isNotFound();
		delete(requester, dto.id()).expectStatus().isNotFound();
		assertThat(comments(operator, ticket.id())).singleElement()
				.satisfies(c -> assertThat(c.attachments()).extracting(AttachmentDto::id).containsExactly(dto.id()));
	}

	@Test
	void uploadIsRecordedInEvents() {
		TicketDto ticket = createTicket(requester);

		uploaded(requester, ticket.id(), null, new Part("a.txt", TEXT));

		assertThat(events(operator, ticket.id())).anySatisfy(event -> {
			assertThat(event.type()).isEqualTo(TicketEventType.ATTACHMENT_ADDED);
			assertThat(event.newValue()).isEqualTo("a.txt");
		});
	}

	@Test
	void downloadHasSafeHeaders() {
		TicketDto ticket = createTicket(requester);
		AttachmentDto dto = uploaded(requester, ticket.id(), null, new Part("отчет.txt", TEXT)).get(0);

		var result = get(requester, content(dto.id())).expectStatus().isOk()
				.expectHeader().valueEquals(HttpHeaders.CONTENT_TYPE, "text/plain")
				.expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
				.expectBody(byte[].class).returnResult();

		assertThat(result.getResponseHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
				.contains("filename*=UTF-8''%D0%BE%D1%82%D1%87%D0%B5%D1%82.txt");
		assertThat(result.getResponseBody()).isEqualTo(TEXT);
	}

	@Test
	void inlineRequiresMatchingSignature() {
		TicketDto ticket = createTicket(requester);
		List<AttachmentDto> result = uploaded(requester, ticket.id(), null, new Part("real.png", PNG),
				new Part("fake.png", TEXT));

		assertThat(disposition(result.get(0).id())).startsWith("inline");
		assertThat(disposition(result.get(1).id())).startsWith("attachment");
	}

	@Test
	void onlyUploaderDeletes() {
		TicketDto ticket = createTicket(requester);
		List<AttachmentDto> result = uploaded(requester, ticket.id(), null, new Part("a.txt", TEXT),
				new Part("b.txt", TEXT));
		Attachment a = attachmentRepository.findById(result.get(0).id()).orElseThrow();
		Path file = storage.path(a.getStorageKey(), a.getCreatedAt());

		delete(operator, a.getId()).expectStatus().isForbidden();
		delete(requester, a.getId()).expectStatus().isNoContent();
		assertThat(file).doesNotExist();

		cancel(ticket.id());
		delete(requester, result.get(1).id()).expectStatus().isEqualTo(422);
	}

	private record Part(String name, byte[] bytes) {
	}

	private RestTestClient.ResponseSpec upload(User actor, Long ticketId, String commentId, Part... parts) {
		MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
		for (Part part : parts) {
			body.add("files", AttachmentMultipart.file(part.name(), part.bytes(), MediaType.APPLICATION_OCTET_STREAM));
		}
		if (commentId != null) {
			body.add("commentId", commentId);
		}
		return client.post().uri("/api/tickets/" + ticketId + "/attachments")
				.header(HttpHeaders.AUTHORIZATION, bearer(actor))
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.body(body)
				.exchange();
	}

	private List<AttachmentDto> uploaded(User actor, Long ticketId, String commentId, Part... parts) {
		return Arrays.asList(upload(actor, ticketId, commentId, parts).expectStatus().isCreated()
				.expectBody(AttachmentDto[].class).returnResult().getResponseBody());
	}

	private List<AttachmentDto> list(User actor, Long ticketId) {
		return Arrays.asList(get(actor, "/api/tickets/" + ticketId + "/attachments").expectStatus().isOk()
				.expectBody(AttachmentDto[].class).returnResult().getResponseBody());
	}

	private CommentDto comment(User actor, Long ticketId, boolean internal) {
		return addComment(actor, ticketId, "Комментарий", internal).expectStatus().isCreated()
				.expectBody(CommentDto.class).returnResult().getResponseBody();
	}

	private void cancel(Long ticketId) {
		changeStatus(operator, ticketId, TicketStatus.CANCELLED, "Отменена", null).expectStatus().isOk();
	}

	private static String content(Long id) {
		return "/api/attachments/" + id + "/content";
	}

	private String disposition(Long id) {
		return get(requester, content(id) + "?inline=true").expectStatus().isOk()
				.expectBody(byte[].class).returnResult()
				.getResponseHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
	}

	private RestTestClient.ResponseSpec delete(User actor, Long id) {
		return client.delete().uri("/api/attachments/" + id)
				.header(HttpHeaders.AUTHORIZATION, bearer(actor))
				.exchange();
	}
}
