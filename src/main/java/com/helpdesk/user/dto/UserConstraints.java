package com.helpdesk.user.dto;

import java.nio.charset.StandardCharsets;

public final class UserConstraints {

	public static final String USERNAME = "^\\s*[A-Za-z0-9._-]{3,100}\\s*$";
	public static final String USERNAME_MSG = "Логин: 3-100 символов: латиница, цифры, . _ -";

	public static final String EMAIL = "^(?=.{1,255}$)\\s*[^\\s@]+@[^\\s@]+\\.[^\\s@]+\\s*$";
	public static final String EMAIL_MSG = "Укажите корректный e-mail";

	public static final String PASSWORD = "^(?s)(?=.*\\p{L})(?=.*\\d).{8,72}$";
	public static final String PASSWORD_MSG = "От 8 до 72 символов, хотя бы одна буква и цифра";

	public static final int BCRYPT_MAX_BYTES = 72;
	public static final String PASSWORD_BYTES_MSG =
			"Пароль слишком длинный: не больше 72 байт (русская буква занимает 2 байта)";

	public static final String FULL_NAME_MSG = "ФИО: от 1 до 255 символов";
	public static final String ROLE_MSG = "Неизвестная роль";
	public static final String GROUP_MSG = "Группа не найдена";

	private UserConstraints() {
	}

	public static boolean fitsBcrypt(String s) {
		return s.getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAX_BYTES;
	}
}
