package com.helpdesk.user.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Правило пароля: шаблон и не больше 72 байт UTF-8 (ограничение BCrypt). null допускается. */
@Constraint(validatedBy = ValidPasswordValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPassword {

	String message() default UserConstraints.PASSWORD_MSG;

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};
}
