package com.helpdesk.attachment.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HexFormat;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Хранение файлов вложений на диске; каталоги создаются при первой записи. */
@Slf4j
@Component
public class FileStorage {

	private final Path root;
	private final Path tmpDir;

	public FileStorage(@Value("${app.attachments.dir}") String dir) {
		this.root = Path.of(dir).toAbsolutePath().normalize();
		this.tmpDir = root.resolve("tmp");
	}

	public Path newTempPath() {
		return tmpDir.resolve(UUID.randomUUID() + ".part");
	}

	/** Пишет поток во временный файл и возвращает SHA-256 содержимого в hex. */
	public String writeTemp(InputStream in, Path temp) {
		try {
			Files.createDirectories(tmpDir);
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			try (DigestInputStream source = new DigestInputStream(in, digest);
					OutputStream out = Files.newOutputStream(temp, StandardOpenOption.CREATE_NEW,
							StandardOpenOption.WRITE)) {
				source.transferTo(out);
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	public Path path(UUID key, Instant createdAt) {
		ZonedDateTime utc = createdAt.atZone(ZoneOffset.UTC);
		Path path = root.resolve("%04d".formatted(utc.getYear()))
				.resolve("%02d".formatted(utc.getMonthValue()))
				.resolve(key.toString())
				.normalize();
		if (!path.startsWith(root)) {
			throw new IllegalStateException("Путь вложения вне каталога хранения: " + path);
		}
		return path;
	}

	public void moveIntoPlace(Path temp, Path target) {
		try {
			Files.createDirectories(target.getParent());
			try {
				Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, target);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public void deleteQuietly(Path p) {
		try {
			Files.deleteIfExists(p);
		} catch (IOException e) {
			log.warn("Не удалось удалить файл вложения {}", p, e);
		}
	}
}
