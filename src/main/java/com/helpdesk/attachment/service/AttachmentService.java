package com.helpdesk.attachment.service;

import com.helpdesk.attachment.dto.AttachmentDto;
import com.helpdesk.attachment.entity.Attachment;
import com.helpdesk.attachment.repository.AttachmentRepository;
import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketComment;
import com.helpdesk.ticket.entity.TicketEventType;
import com.helpdesk.ticket.repository.TicketCommentRepository;
import com.helpdesk.ticket.service.TicketAccessPolicy;
import com.helpdesk.ticket.service.TicketActor;
import com.helpdesk.ticket.service.TicketSupport;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
public class AttachmentService {

	private static final int MAX_FILES = 5;
	private static final int SIGNATURE_LENGTH = 12;

	private final TicketSupport support;
	private final TicketCommentRepository commentRepository;
	private final AttachmentRepository attachmentRepository;
	private final AttachmentMapper mapper;
	private final FileStorage storage;
	private final Clock clock;
	private final Set<String> allowedExtensions;

	public AttachmentService(TicketSupport support, TicketCommentRepository commentRepository,
			AttachmentRepository attachmentRepository, AttachmentMapper mapper, FileStorage storage, Clock clock,
			@Value("${app.attachments.allowed-extensions}") List<String> allowedExtensions) {
		this.support = support;
		this.commentRepository = commentRepository;
		this.attachmentRepository = attachmentRepository;
		this.mapper = mapper;
		this.storage = storage;
		this.clock = clock;
		this.allowedExtensions = allowedExtensions.stream()
				.map(e -> e.trim().toLowerCase(Locale.ROOT))
				.filter(e -> !e.isEmpty())
				.collect(Collectors.toUnmodifiableSet());
	}

	@Transactional
	public List<AttachmentDto> upload(AuthUser user, Long ticketId, List<MultipartFile> files, String commentId) {
		if (files == null || files.isEmpty() || files.size() > MAX_FILES) {
			throw invalid("files", "Прикрепите от 1 до 5 файлов");
		}
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(ticketId, actor);
		if (TicketAccessPolicy.isTerminal(ticket.getStatus())) {
			throw closed();
		}
		if (!TicketAccessPolicy.permissions(actor, ticket).canAttach()) {
			throw forbidden();
		}
		List<String> names = new ArrayList<>();
		List<String> extensions = new ArrayList<>();
		for (MultipartFile file : files) {
			String name = AttachmentFiles.sanitizeFileName(file.getOriginalFilename());
			String extension = AttachmentFiles.extension(name);
			if (!allowedExtensions.contains(extension)) {
				throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "ATTACHMENT_TYPE_NOT_ALLOWED",
						"Тип файла не поддерживается");
			}
			names.add(name);
			extensions.add(extension);
		}
		if (files.stream().anyMatch(file -> file.getSize() == 0)) {
			throw invalid("files", "Файл пустой");
		}
		TicketComment comment = commentId == null ? null : requireComment(commentId, ticket, actor);
		boolean internal = comment != null && comment.isInternal();
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);

		List<Path> temps = new ArrayList<>();
		List<Path> finals = new ArrayList<>();
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status == STATUS_ROLLED_BACK) {
					temps.forEach(storage::deleteQuietly);
					finals.forEach(storage::deleteQuietly);
				} else if (status == STATUS_COMMITTED) {
					temps.forEach(storage::deleteQuietly); // после перемещения - no-op
				} else {
					log.warn("Исход транзакции загрузки вложений неизвестен; файлы оставлены: {}", finals);
				}
			}
		});
		List<Attachment> saved = new ArrayList<>();
		for (int i = 0; i < files.size(); i++) {
			MultipartFile file = files.get(i);
			Path temp = storage.newTempPath();
			temps.add(temp); // до записи: частичный файл тоже удалится
			String sha256;
			try (InputStream in = file.getInputStream()) {
				sha256 = storage.writeTemp(in, temp);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			Attachment a = new Attachment();
			a.setTicketId(ticket.getId());
			a.setCommentId(comment == null ? null : comment.getId());
			a.setUploaderId(actor.id());
			a.setOriginalName(names.get(i));
			a.setContentType(AttachmentFiles.contentTypeFor(extensions.get(i)));
			a.setSizeBytes(file.getSize());
			a.setStorageKey(UUID.randomUUID());
			a.setSha256(sha256);
			a.setInternal(internal);
			a.setCreatedAt(now);
			saved.add(attachmentRepository.save(a));
			support.addEvent(ticket, TicketEventType.ATTACHMENT_ADDED, actor.id(), null, names.get(i), now);
		}
		attachmentRepository.flush(); // ошибки ограничений - до перемещения
		for (int i = 0; i < saved.size(); i++) {
			Path target = storage.path(saved.get(i).getStorageKey(), now);
			finals.add(target);
			storage.moveIntoPlace(temps.get(i), target);
		}
		return mapper.toDtos(saved, ticket, actor);
	}

	@Transactional(readOnly = true)
	public List<AttachmentDto> list(AuthUser user, Long ticketId) {
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(ticketId, actor);
		List<Attachment> items = attachmentRepository.findByTicketIdOrderByCreatedAtAscIdAsc(ticket.getId()).stream()
				.filter(a -> TicketAccessPolicy.commentVisible(actor.role(), a.isInternal()))
				.toList();
		return mapper.toDtos(items, ticket, actor);
	}

	@Transactional(readOnly = true)
	public AttachmentContent content(AuthUser user, Long id, boolean inlineRequested) {
		Attachment a = require(id);
		TicketActor actor = support.actor(user);
		support.requireVisible(a.getTicketId(), actor);
		requireAttachmentVisible(a, actor);
		Path path = storage.path(a.getStorageKey(), a.getCreatedAt());
		if (!Files.isRegularFile(path)) {
			log.warn("Нет файла вложения {}: {}", a.getId(), path);
			throw notFound();
		}
		String contentType = a.getContentType();
		boolean inline = inlineRequested && AttachmentFiles.isInlineType(contentType)
				&& AttachmentFiles.signatureMatches(contentType, head(path));
		return new AttachmentContent(path, contentType,
				AttachmentFiles.contentDisposition(a.getOriginalName(), inline));
	}

	@Transactional
	public void delete(AuthUser user, Long id) {
		Attachment a = require(id);
		TicketActor actor = support.actor(user);
		Ticket ticket = support.requireVisible(a.getTicketId(), actor);
		requireAttachmentVisible(a, actor);
		if (TicketAccessPolicy.isTerminal(ticket.getStatus())) {
			throw closed();
		}
		if (!TicketAccessPolicy.canDeleteAttachment(actor, ticket, a.getUploaderId())) {
			throw forbidden();
		}
		Path path = storage.path(a.getStorageKey(), a.getCreatedAt());
		attachmentRepository.delete(a);
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				storage.deleteQuietly(path);
			}
		});
	}

	private Attachment require(Long id) {
		return attachmentRepository.findById(id).orElseThrow(AttachmentService::notFound);
	}

	private void requireAttachmentVisible(Attachment a, TicketActor actor) {
		if (!TicketAccessPolicy.commentVisible(actor.role(), a.isInternal())) {
			throw notFound();
		}
	}

	private TicketComment requireComment(String commentId, Ticket ticket, TicketActor actor) {
		TicketComment comment = commentId.matches("\\d{1,18}")
				? commentRepository.findById(Long.parseLong(commentId)).orElse(null)
				: null;
		if (comment == null || !comment.getTicketId().equals(ticket.getId())
				|| !TicketAccessPolicy.commentVisible(actor.role(), comment.isInternal())
				|| !comment.getAuthorId().equals(actor.id())) {
			throw invalid("commentId", "Комментарий не найден");
		}
		return comment;
	}

	private static byte[] head(Path path) {
		try (InputStream in = Files.newInputStream(path)) {
			return in.readNBytes(SIGNATURE_LENGTH);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static ApiException invalid(String field, String message) {
		return Problems.validation(List.of(new ApiFieldError(field, message)));
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Вложение не найдено.");
	}

	private static ApiException closed() {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TICKET_CLOSED", "Заявка закрыта.");
	}

	private static ApiException forbidden() {
		return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав.");
	}
}
