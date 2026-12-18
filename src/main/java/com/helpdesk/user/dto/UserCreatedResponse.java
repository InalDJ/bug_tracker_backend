package com.helpdesk.user.dto;

public record UserCreatedResponse(UserDto user, String temporaryPassword) {
}
