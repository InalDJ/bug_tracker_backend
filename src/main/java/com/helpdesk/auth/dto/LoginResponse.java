package com.helpdesk.auth.dto;

import com.helpdesk.user.dto.UserDto;
import java.time.Instant;

public record LoginResponse(String accessToken, String tokenType, Instant expiresAt, UserDto user) {
}
