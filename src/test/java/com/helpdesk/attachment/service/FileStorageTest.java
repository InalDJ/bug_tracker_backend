package com.helpdesk.attachment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileStorageTest {

	@TempDir
	Path dir;

	@Test
	void writeTempReturnsSha256() throws IOException {
		FileStorage storage = new FileStorage(dir.toString());
		Path temp = storage.newTempPath();

		String sha256 = storage.writeTemp(new ByteArrayInputStream("abc".getBytes(StandardCharsets.US_ASCII)), temp);

		assertThat(sha256).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
		assertThat(Files.readString(temp)).isEqualTo("abc");
	}

	@Test
	void pathUsesUtcYearAndMonth() {
		FileStorage storage = new FileStorage(dir.toString());
		UUID key = UUID.randomUUID();

		Path path = storage.path(key, Instant.parse("2026-01-31T22:30:00Z"));

		assertThat(path).isEqualTo(dir.toAbsolutePath().normalize().resolve("2026").resolve("01")
				.resolve(key.toString()));
	}

	@Test
	void moveIntoPlaceCreatesParents() {
		FileStorage storage = new FileStorage(dir.toString());
		Path temp = storage.newTempPath();
		storage.writeTemp(new ByteArrayInputStream(new byte[] {1}), temp);
		Path target = storage.path(UUID.randomUUID(), Instant.parse("2026-06-09T09:00:00Z"));

		storage.moveIntoPlace(temp, target);

		assertThat(target).isRegularFile();
		assertThat(temp).doesNotExist();
	}

	@Test
	void storedFileIsReadableByNewInstance() throws IOException {
		FileStorage before = new FileStorage(dir.toString());
		UUID key = UUID.randomUUID();
		Instant createdAt = Instant.parse("2026-06-09T09:00:00Z");
		Path temp = before.newTempPath();
		before.writeTemp(new ByteArrayInputStream("abc".getBytes(StandardCharsets.US_ASCII)), temp);
		before.moveIntoPlace(temp, before.path(key, createdAt));

		FileStorage afterRestart = new FileStorage(dir.toString());

		assertThat(Files.readString(afterRestart.path(key, createdAt))).isEqualTo("abc");
	}

	@Test
	void deleteQuietlyIgnoresMissingFile() {
		FileStorage storage = new FileStorage(dir.toString());

		assertThatCode(() -> storage.deleteQuietly(dir.resolve("missing"))).doesNotThrowAnyException();
	}
}
