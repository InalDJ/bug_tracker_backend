package com.helpdesk.user.dto;

import com.helpdesk.user.entity.UserRole;
import java.util.List;

public record UserLookupDto(Long id, String fullName, UserRole role, List<Long> groupIds) {
}
