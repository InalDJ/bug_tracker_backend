package com.helpdesk.common.exception;

import java.io.IOException;

/** Тело запроса без Content-Length превысило лимит при чтении. */
public class RequestBodyTooLargeException extends IOException {

	public RequestBodyTooLargeException() {
		super("Слишком большой запрос.");
	}
}
