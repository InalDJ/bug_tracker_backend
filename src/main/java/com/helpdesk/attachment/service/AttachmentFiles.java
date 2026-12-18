package com.helpdesk.attachment.service;

import static java.util.Map.entry;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.ContentDisposition;

/** Имена, типы и заголовки файлов вложений. */
final class AttachmentFiles {

	private static final int MAX_NAME = 255;

	private static final Set<String> INLINE_TYPES = Set.of("image/png", "image/jpeg", "image/gif", "image/webp");

	private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
			entry("png", "image/png"),
			entry("jpg", "image/jpeg"),
			entry("jpeg", "image/jpeg"),
			entry("gif", "image/gif"),
			entry("webp", "image/webp"),
			entry("pdf", "application/pdf"),
			entry("txt", "text/plain"),
			entry("log", "text/plain"),
			entry("csv", "text/csv"),
			entry("zip", "application/zip"),
			entry("7z", "application/x-7z-compressed"),
			entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
			entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
			// не image/*, чтобы клиент не пытался строить превью
			entry("dwg", "application/acad"));

	private AttachmentFiles() {
	}

	static String sanitizeFileName(String raw) {
		if (raw == null) {
			return "";
		}
		String name = raw.substring(Math.max(raw.lastIndexOf('/'), raw.lastIndexOf('\\')) + 1);
		StringBuilder sb = new StringBuilder(name.length());
		name.codePoints()
				.filter(cp -> !Character.isISOControl(cp) && Character.getType(cp) != Character.FORMAT)
				.forEach(sb::appendCodePoint);
		String clean = sb.toString().strip();
		if (clean.length() <= MAX_NAME) {
			return clean;
		}
		int dot = clean.lastIndexOf('.');
		String ext = dot > 0 && clean.length() - dot <= 16 ? clean.substring(dot) : "";
		int keep = MAX_NAME - ext.length();
		if (Character.isLowSurrogate(clean.charAt(keep))) {
			keep--;
		}
		return clean.substring(0, keep) + ext;
	}

	static String extension(String name) { // как в моке: после последней точки, нижний регистр
		int dot = name.lastIndexOf('.');
		return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
	}

	static boolean signatureMatches(String contentType, byte[] h) {
		return switch (contentType) {
			case "image/png" -> startsWith(h, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
			case "image/jpeg" -> startsWith(h, 0, 0xFF, 0xD8, 0xFF);
			case "image/gif" -> startsWith(h, 0, 'G', 'I', 'F', '8', '7', 'a')
					|| startsWith(h, 0, 'G', 'I', 'F', '8', '9', 'a');
			case "image/webp" -> startsWith(h, 0, 'R', 'I', 'F', 'F') && startsWith(h, 8, 'W', 'E', 'B', 'P');
			default -> false;
		};
	}

	static String contentTypeFor(String ext) {
		return CONTENT_TYPES.getOrDefault(ext, "application/octet-stream");
	}

	static boolean isInlineType(String contentType) {
		return INLINE_TYPES.contains(contentType);
	}

	static String contentDisposition(String fileName, boolean inline) {
		return (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
				.filename(fileName, StandardCharsets.UTF_8)
				.build()
				.toString();
	}

	private static boolean startsWith(byte[] h, int offset, int... sig) {
		if (h.length < offset + sig.length) {
			return false;
		}
		for (int i = 0; i < sig.length; i++) {
			if ((h[offset + i] & 0xFF) != sig[i]) {
				return false;
			}
		}
		return true;
	}
}
