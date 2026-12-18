package com.helpdesk.attachment.service;

import java.nio.file.Path;

public record AttachmentContent(Path path, String contentType, String contentDisposition) {
}
