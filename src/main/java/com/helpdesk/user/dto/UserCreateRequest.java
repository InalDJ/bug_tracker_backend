package com.helpdesk.user.dto;

import com.helpdesk.user.entity.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record UserCreateRequest(
		@NotNull(message = UserConstraints.USERNAME_MSG)
		@Pattern(regexp = UserConstraints.USERNAME, message = UserConstraints.USERNAME_MSG)
		String username,
		@NotBlank(message = UserConstraints.FULL_NAME_MSG)
		@Size(max = 255, message = UserConstraints.FULL_NAME_MSG)
		@Pattern(regexp = "[^\\p{Cc}\\u2028\\u2029]*", message = "Недопустимые символы")
		String fullName,
		@NotNull(message = UserConstraints.EMAIL_MSG)
		@Pattern(regexp = UserConstraints.EMAIL, message = UserConstraints.EMAIL_MSG)
		String email,
		@NotNull(message = UserConstraints.ROLE_MSG)
		UserRole role,
		@ValidPassword
		String password,
		@NotNull(message = UserConstraints.GROUP_MSG)
		List<@NotNull(message = UserConstraints.GROUP_MSG) Long> groupIds) {
}
