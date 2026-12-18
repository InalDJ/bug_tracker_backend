package com.helpdesk.auth.dto;

import com.helpdesk.user.dto.UserConstraints;
import com.helpdesk.user.dto.ValidPassword;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record ChangePasswordRequest(
		@NotEmpty(message = "Укажите текущий пароль")
		String currentPassword,
		@NotNull(message = UserConstraints.PASSWORD_MSG)
		@ValidPassword
		String newPassword) {
}
