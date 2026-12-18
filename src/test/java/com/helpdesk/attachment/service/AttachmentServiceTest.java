package com.helpdesk.attachment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.attachment.entity.Attachment;
import com.helpdesk.attachment.repository.AttachmentRepository;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketComment;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.repository.TicketCommentRepository;
import com.helpdesk.ticket.service.TicketActor;
import com.helpdesk.ticket.service.TicketSupport;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@ExtendWith(MockitoExtension.class)
class AttachmentServiceTest {

	private static final long TICKET_ID = 10L;
	private static final Instant NOW = Instant.parse("2026-03-01T10:00:00.123456789Z");
	private static final String ABC_SHA = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};

	@TempDir
	private Path root;

	@Mock
	private TicketSupport support;

	@Mock
	private TicketCommentRepository commentRepository;

	@Mock
	private AttachmentRepository attachmentRepository;

	@Mock
	private UserRepository userRepository;

	private final AuthUser user = mock(AuthUser.class);
	private final Ticket ticket = new Ticket();
	private FileStorage storage;
	private AttachmentService service;

	@BeforeEach
	void setUp() {
		TransactionSynchronizationManager.initSynchronization();
		storage = new FileStorage(root.toString());
		service = new AttachmentService(support, commentRepository, attachmentRepository,
				new AttachmentMapper(attachmentRepository, userRepository), storage,
				Clock.fixed(NOW, ZoneOffset.UTC), List.of(" PNG ", "txt", "pdf", ""));
		ticket.setId(TICKET_ID);
		ticket.setRequesterId(1L);
		ticket.setStatus(TicketStatus.NEW);
		actingAs(1L, UserRole.REQUESTER);
		lenient().when(support.requireVisible(any(), any())).thenReturn(ticket);
		AtomicLong ids = new AtomicLong();
		lenient().when(attachmentRepository.save(any())).thenAnswer(invocation -> {
			Attachment a = invocation.getArgument(0);
			a.setId(ids.incrementAndGet());
			return a;
		});
		lenient().when(userRepository.findAllById(anyIterable()))
				.thenReturn(List.of(person(1L, UserRole.REQUESTER), person(2L, UserRole.OPERATOR)));
	}

	@AfterEach
	void tearDown() {
		TransactionSynchronizationManager.clearSynchronization();
	}

	@Test
	void tooManyFilesAreRejectedBeforeTicketLookup() {
		List<MultipartFile> files = Collections.nCopies(6, file("a.txt", "abc"));

		assertInvalid(() -> service.upload(user, 999L, files, null), "files", "Прикрепите от 1 до 5 файлов");
	}

	@Test
	void noFilesAreRejected() {
		assertInvalid(() -> service.upload(user, TICKET_ID, List.of(), null), "files",
				"Прикрепите от 1 до 5 файлов");
	}

	@Test
	void terminalTicketIsCheckedBeforeExtension() {
		ticket.setStatus(TicketStatus.CLOSED);

		assertStatus(() -> service.upload(user, TICKET_ID, List.of(file("a.exe", "abc")), null), 422,
				"TICKET_CLOSED");
	}

	@Test
	void extensionIsCheckedBeforeComment() {
		assertStatus(() -> service.upload(user, TICKET_ID, List.of(file("a.exe", "abc")), "abc"), 415,
				"ATTACHMENT_TYPE_NOT_ALLOWED");
	}

	@Test
	void emptyFileIsRejected() {
		assertInvalid(() -> service.upload(user, TICKET_ID, List.of(file("a.txt", "")), null), "files",
				"Файл пустой");
	}

	@ParameterizedTest
	@ValueSource(strings = {"abc", ""})
	void malformedCommentIdIsRejected(String commentId) {
		assertInvalid(() -> service.upload(user, TICKET_ID, List.of(file("a.txt", "abc")), commentId), "commentId",
				"Комментарий не найден");
	}

	@Test
	void commentOfAnotherTicketIsRejected() {
		comment(5L, 11L, false, 1L);

		assertInvalid(() -> service.upload(user, TICKET_ID, List.of(file("a.txt", "abc")), "5"), "commentId",
				"Комментарий не найден");
	}

	@Test
	void internalCommentIsHiddenFromRequester() {
		comment(5L, TICKET_ID, true, 2L);

		assertInvalid(() -> service.upload(user, TICKET_ID, List.of(file("a.txt", "abc")), "5"), "commentId",
				"Комментарий не найден");
	}

	@Test
	void commentOfAnotherAuthorIsRejected() {
		comment(5L, TICKET_ID, false, 2L);

		assertInvalid(() -> service.upload(user, TICKET_ID, List.of(file("a.txt", "abc")), "5"), "commentId",
				"Комментарий не найден");
	}

	@Test
	void staffUploadToInternalCommentIsInternal() {
		actingAs(2L, UserRole.OPERATOR);
		comment(5L, TICKET_ID, true, 2L);

		List<AttachmentDto> result = service.upload(user, TICKET_ID, List.of(file("a.txt", "abc")), "5");

		assertThat(result).singleElement().satisfies(dto -> {
			assertThat(dto.internal()).isTrue();
			assertThat(dto.commentId()).isEqualTo(5L);
		});
	}

	@Test
	void uploadStoresRowsEventsAndFiles() throws IOException {
		List<MultipartFile> files = List.of(
				new MockMultipartFile("files", "a.png", "text/html", "abc".getBytes(StandardCharsets.UTF_8)),
				file("b.txt", "abc"));

		List<AttachmentDto> result = service.upload(user, TICKET_ID, files, null);
		complete(TransactionSynchronization.STATUS_COMMITTED);

		assertThat(result).extracting(AttachmentDto::fileName).containsExactly("a.png", "b.txt");
		ArgumentCaptor<Attachment> saved = ArgumentCaptor.forClass(Attachment.class);
		verify(attachmentRepository, org.mockito.Mockito.times(2)).save(saved.capture());
		Attachment first = saved.getAllValues().get(0);
		assertThat(first.getContentType()).isEqualTo("image/png");
		assertThat(first.getSha256()).isEqualTo(ABC_SHA);
		assertThat(first.getSizeBytes()).isEqualTo(3);
		assertThat(first.getCreatedAt()).isEqualTo(Instant.parse("2026-03-01T10:00:00.123456Z"));
		for (Attachment a : saved.getAllValues()) {
			assertThat(storage.path(a.getStorageKey(), a.getCreatedAt())).isRegularFile();
		}
		verify(support).addEvent(ticket, TicketEventType.ATTACHMENT_ADDED, 1L, null, "a.png", first.getCreatedAt());
		verify(support).addEvent(ticket, TicketEventType.ATTACHMENT_ADDED, 1L, null, "b.txt", first.getCreatedAt());
		assertThat(regularFiles(root.resolve("tmp"))).isEmpty();
	}

	@Test
	void rollbackLeavesNoFiles() throws IOException {
		doThrow(new IllegalStateException("flush")).when(attachmentRepository).flush();

		assertThatThrownBy(() -> service.upload(user, TICKET_ID, List.of(file("a.txt", "abc")), null))
				.isInstanceOf(IllegalStateException.class);
		complete(TransactionSynchronization.STATUS_ROLLED_BACK);

		assertThat(regularFiles(root)).isEmpty();
	}

	@Test
	void internalAttachmentIsNotFoundForRequesterEvenOnClosedTicket() {
		attachment(7L, 2L, "a.txt", "text/plain", true);
		ticket.setStatus(TicketStatus.CLOSED);

		assertStatus(() -> service.delete(user, 7L), 404, "NOT_FOUND");
	}

	@Test
	void otherUserCannotDelete() {
		attachment(7L, 2L, "a.txt", "text/plain", false);

		assertStatus(() -> service.delete(user, 7L), 403, "FORBIDDEN");
	}

	@Test
	void adminDeletesRowAndFileAfterCommit() {
		actingAs(3L, UserRole.ADMIN);
		Attachment a = attachment(7L, 2L, "a.txt", "text/plain", false);
		Path path = write(a, "abc".getBytes(StandardCharsets.UTF_8));

		service.delete(user, 7L);

		verify(attachmentRepository).delete(a);
		assertThat(path).exists();
		TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
		assertThat(path).doesNotExist();
	}

	@Test
	void realImageIsInline() {
		write(attachment(7L, 1L, "a.png", "image/png", false), PNG);

		assertThat(service.content(user, 7L, true).contentDisposition()).startsWith("inline");
	}

	@Test
	void fakeImageIsDownloaded() {
		write(attachment(7L, 1L, "a.png", "image/png", false), "text".getBytes(StandardCharsets.UTF_8));

		assertThat(service.content(user, 7L, true).contentDisposition()).startsWith("attachment");
	}

	@Test
	void pdfIsNeverInline() {
		write(attachment(7L, 1L, "a.pdf", "application/pdf", false), PNG);

		assertThat(service.content(user, 7L, true).contentDisposition()).startsWith("attachment");
	}

	@Test
	void missingFileIsNotFound() {
		attachment(7L, 1L, "a.txt", "text/plain", false);

		assertStatus(() -> service.content(user, 7L, false), 404, "NOT_FOUND");
	}

	@Test
	void internalContentIsHiddenFromRequester() {
		write(attachment(7L, 2L, "a.txt", "text/plain", true), PNG);

		assertStatus(() -> service.content(user, 7L, false), 404, "NOT_FOUND");
	}

	private void actingAs(long id, UserRole role) {
		lenient().when(support.actor(any())).thenReturn(new TicketActor(id, role, Set.of()));
	}

	private void comment(long id, long ticketId, boolean internal, long authorId) {
		TicketComment comment = new TicketComment();
		comment.setId(id);
		comment.setTicketId(ticketId);
		comment.setAuthorId(authorId);
		comment.setInternal(internal);
		when(commentRepository.findById(id)).thenReturn(Optional.of(comment));
	}

	private Attachment attachment(long id, long uploaderId, String name, String contentType, boolean internal) {
		Attachment a = new Attachment();
		a.setId(id);
		a.setTicketId(TICKET_ID);
		a.setUploaderId(uploaderId);
		a.setOriginalName(name);
		a.setContentType(contentType);
		a.setStorageKey(UUID.randomUUID());
		a.setInternal(internal);
		a.setCreatedAt(NOW);
		when(attachmentRepository.findById(id)).thenReturn(Optional.of(a));
		return a;
	}

	private Path write(Attachment a, byte[] bytes) {
		Path path = storage.path(a.getStorageKey(), a.getCreatedAt());
		try {
			Files.createDirectories(path.getParent());
			return Files.write(path, bytes);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static User person(long id, UserRole role) {
		User person = new User();
		person.setId(id);
		person.setFullName("user" + id);
		person.setRole(role);
		return person;
	}

	private static MockMultipartFile file(String name, String body) {
		return new MockMultipartFile("files", name, "text/plain", body.getBytes(StandardCharsets.UTF_8));
	}

	private static void complete(int status) {
		new ArrayList<>(TransactionSynchronizationManager.getSynchronizations())
				.forEach(sync -> sync.afterCompletion(status));
	}

	private static List<Path> regularFiles(Path dir) throws IOException {
		try (Stream<Path> paths = Files.walk(dir)) {
			return paths.filter(Files::isRegularFile).toList();
		}
	}

	private static void assertStatus(ThrowingCallable call, int status, String code) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> {
			assertThat(e.getStatus().value()).isEqualTo(status);
			assertThat(e.getCode()).isEqualTo(code);
		});
	}

	private static void assertInvalid(ThrowingCallable call, String field, String message) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> {
			assertThat(e.getStatus().value()).isEqualTo(400);
			assertThat(e.getCode()).isEqualTo("VALIDATION_FAILED");
			assertThat(e.getErrors()).singleElement().satisfies(error -> {
				assertThat(error.field()).isEqualTo(field);
				assertThat(error.message()).isEqualTo(message);
			});
		});
	}
}
