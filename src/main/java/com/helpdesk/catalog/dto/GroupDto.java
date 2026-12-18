package com.helpdesk.catalog.dto;

import com.helpdesk.user.dto.UserShortDto;
import java.util.List;

public record GroupDto(Long id, String name, List<UserShortDto> members, List<Long> categoryIds) {
}
