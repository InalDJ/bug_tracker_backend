package com.helpdesk.catalog.dto;

import java.util.List;

public record GroupUpsertRequest(String name, List<Long> memberIds, List<Long> categoryIds) {
}
