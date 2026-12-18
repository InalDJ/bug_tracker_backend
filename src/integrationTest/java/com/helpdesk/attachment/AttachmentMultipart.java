package com.helpdesk.attachment;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Часть multipart-запроса с файлом; имя файла передается в UTF-8 без указания кодировки. */
final class AttachmentMultipart {

	private AttachmentMultipart() {
	}

	static HttpEntity<byte[]> file(String name, byte[] bytes, MediaType type) {
		HttpHeaders h = new HttpHeaders();
		h.setContentDisposition(ContentDisposition.formData().name("files").filename(name).build());
		h.setContentType(type);
		return new HttpEntity<>(bytes, h);
	}
}
