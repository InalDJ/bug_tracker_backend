package com.helpdesk.user.repository;

import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import java.util.Collection;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class UserSpecifications {

	private UserSpecifications() {
	}

	public static Specification<User> text(String q) {
		String pattern = "%" + escape(q.toLowerCase(Locale.ROOT)) + "%";
		return (root, query, cb) -> cb.or(
				cb.like(cb.lower(root.get("username")), pattern, '\\'),
				cb.like(cb.lower(root.get("fullName")), pattern, '\\'),
				cb.like(cb.lower(root.get("email")), pattern, '\\'));
	}

	public static Specification<User> role(UserRole role) {
		return (root, query, cb) -> cb.equal(root.get("role"), role);
	}

	public static Specification<User> roleIn(Collection<UserRole> roles) {
		return (root, query, cb) -> root.get("role").in(roles);
	}

	public static Specification<User> memberOf(Long groupId) {
		return (root, query, cb) -> cb.equal(root.join("groups").get("id"), groupId);
	}

	public static Specification<User> active(boolean active) {
		return (root, query, cb) -> cb.equal(root.get("active"), active);
	}

	// Экранирование спецсимволов LIKE
	private static String escape(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}
}
