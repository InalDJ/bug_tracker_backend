package com.helpdesk.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

public record LoginRequest(
		@NotBlank(message = "Укажите логин") String username,
		@NotEmpty(message = "Укажите пароль") String password) {
}
