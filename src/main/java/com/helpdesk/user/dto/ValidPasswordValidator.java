package com.helpdesk.user.dto;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.regex.Pattern;

public class ValidPasswordValidator implements ConstraintValidator<ValidPassword, String> {

	private static final Pattern PATTERN = Pattern.compile(UserConstraints.PASSWORD);

	@Override
	public boolean isValid(String value, ConstraintValidatorContext context) {
		if (value == null) {
			return true;
		}
		if (!PATTERN.matcher(value).matches()) {
			return false;
		}
		if (!UserConstraints.fitsBcrypt(value)) {
			context.disableDefaultConstraintViolation();
			context.buildConstraintViolationWithTemplate(UserConstraints.PASSWORD_BYTES_MSG)
					.addConstraintViolation();
			return false;
		}
		return true;
	}
}
