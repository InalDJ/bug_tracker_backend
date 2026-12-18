package com.helpdesk.common.exception;

import java.util.Locale;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.http.HttpStatus;

/** Нарушения ограничений БД, которые проверки сервисов пропустили из-за параллельного запроса. */
public final class ConstraintViolations {

	private ConstraintViolations() {
	}

	public static Optional<ApiException> toApiException(Throwable ex) {
		Throwable current = ex;
		for (int depth = 0; current != null && depth < 20; depth++) {
			if (current instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
				return map(violation.getConstraintName(), violation.getSQL());
			}
			current = current.getCause();
		}
		return Optional.empty();
	}

	private static Optional<ApiException> map(String constraintName, String sql) {
		String name = constraintName.substring(constraintName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
		return Optional.ofNullable(switch (name) {
			case "ux_users_username_lower" -> taken("USERNAME_TAKEN", "Логин уже занят", "username");
			case "ux_users_email_lower" -> taken("EMAIL_TAKEN", "E-mail уже используется", "email");
			case "ux_category_parent_name" -> taken("CATEGORY_NAME_TAKEN", "Категория с таким названием уже есть",
					"name");
			case "ux_executor_group_name" -> taken("GROUP_NAME_TAKEN", "Группа с таким названием уже есть", "name");
			case "ticket_category_id_fkey", "category_parent_id_fkey" -> isDelete(sql)
					? new ApiException(HttpStatus.CONFLICT, "CATEGORY_IN_USE",
							"Категорию нельзя удалить: есть заявки или подкатегории.")
					: null;
			default -> null;
		});
	}

	private static boolean isDelete(String sql) {
		return sql != null && sql.strip().toLowerCase(Locale.ROOT).startsWith("delete");
	}

	private static ApiException taken(String code, String message, String field) {
		return Problems.field(HttpStatus.CONFLICT, code, message + ".", field, message);
	}
}
