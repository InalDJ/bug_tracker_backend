package com.helpdesk.attachment.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class AttachmentFilesTest {

	@Test
	void sanitizeCutsPath() {
		assertThat(AttachmentFiles.sanitizeFileName("C:\\dir\\a.png")).isEqualTo("a.png");
		assertThat(AttachmentFiles.sanitizeFileName("../../etc/passwd")).isEqualTo("passwd");
	}

	@Test
	void sanitizeRemovesControlAndFormatCharacters() {
		assertThat(AttachmentFiles.sanitizeFileName("a\r\nb.txt")).isEqualTo("ab.txt");
		assertThat(AttachmentFiles.sanitizeFileName("x\u202Egnp.exe")).isEqualTo("xgnp.exe");
	}

	@Test
	void sanitizeReturnsEmptyForNullAndBlank() {
		assertThat(AttachmentFiles.sanitizeFileName(null)).isEmpty();
		assertThat(AttachmentFiles.sanitizeFileName("   ")).isEmpty();
	}

	@Test
	void sanitizeCutsLongNameKeepingExtension() {
		String name = AttachmentFiles.sanitizeFileName("a".repeat(296) + ".pdf");

		assertThat(name).hasSize(255).endsWith(".pdf");
	}

	@Test
	void sanitizeDoesNotSplitSurrogatePair() {
		String name = AttachmentFiles.sanitizeFileName("a".repeat(250) + "\uD83D\uDE00" + "b".repeat(10) + ".txt");

		assertThat(name).isEqualTo("a".repeat(250) + ".txt");
	}

	@Test
	void extensionIsLowercaseAfterLastDot() {
		assertThat(AttachmentFiles.extension(".png")).isEqualTo("png");
		assertThat(AttachmentFiles.extension("A.PNG")).isEqualTo("png");
		assertThat(AttachmentFiles.extension("noext")).isEmpty();
	}

	@Test
	void signatureMatchesKnownImages() {
		assertThat(AttachmentFiles.signatureMatches("image/png", bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)))
				.isTrue();
		assertThat(AttachmentFiles.signatureMatches("image/jpeg", bytes(0xFF, 0xD8, 0xFF, 0xE0))).isTrue();
		assertThat(AttachmentFiles.signatureMatches("image/gif", ascii("GIF87a"))).isTrue();
		assertThat(AttachmentFiles.signatureMatches("image/gif", ascii("GIF89a"))).isTrue();
		assertThat(AttachmentFiles.signatureMatches("image/webp", ascii("RIFF0000WEBP"))).isTrue();
	}

	@Test
	void signatureRejectsOtherContent() {
		byte[] text = ascii("hello, world");

		assertThat(AttachmentFiles.signatureMatches("image/png", text)).isFalse();
		assertThat(AttachmentFiles.signatureMatches("image/jpeg", text)).isFalse();
		assertThat(AttachmentFiles.signatureMatches("image/gif", text)).isFalse();
		assertThat(AttachmentFiles.signatureMatches("image/webp", ascii("RIFF0000WAVE"))).isFalse();
		assertThat(AttachmentFiles.signatureMatches("image/png", bytes(0x89, 'P'))).isFalse();
		assertThat(AttachmentFiles.signatureMatches("image/webp", ascii("RIFF"))).isFalse();
	}

	@Test
	void contentDispositionEncodesCyrillicName() {
		assertThat(AttachmentFiles.contentDisposition("отчет.txt", false))
				.startsWith("attachment")
				.contains("filename*=UTF-8''%D0%BE%D1%82%D1%87%D0%B5%D1%82.txt");
	}

	@Test
	void contentDispositionEscapesQuote() {
		assertThat(AttachmentFiles.contentDisposition("a\";b.txt", false))
				.doesNotContain("\r", "\n")
				.matches("attachment; filename=\"(?:[^\"\\\\]|\\\\.)*\"; filename\\*=UTF-8''a%22%3Bb\\.txt");
	}

	@Test
	void contentDispositionInline() {
		assertThat(AttachmentFiles.contentDisposition("a.png", true)).startsWith("inline");
	}

	private static byte[] ascii(String s) {
		return s.getBytes(StandardCharsets.US_ASCII);
	}

	private static byte[] bytes(int... values) {
		byte[] result = new byte[values.length];
		for (int i = 0; i < values.length; i++) {
			result[i] = (byte) values[i];
		}
		return result;
	}
}
