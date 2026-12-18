package com.helpdesk.report.dto;

import java.time.LocalDate;

public record TimelinePointDto(LocalDate bucketStart, long created, long closed) {
}
