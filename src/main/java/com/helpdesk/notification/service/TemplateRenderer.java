package com.helpdesk.notification.service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Подстановка {{переменная}} (эталон: rules/template-render.ts). */
public final class TemplateRenderer {

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([^{}]*?)\\s*\\}\\}");

	private TemplateRenderer() {
	}

	public static List<String> placeholders(String text) {
		Set<String> names = new LinkedHashSet<>();
		Matcher m = PLACEHOLDER.matcher(text);
		while (m.find()) {
			names.add(m.group(1));
		}
		return List.copyOf(names);
	}

	public static List<String> unknownVariables(String text, Collection<String> allowed) {
		return placeholders(text).stream().filter(name -> !allowed.contains(name)).toList();
	}

	public static String render(String text, Map<String, String> values) {
		Matcher m = PLACEHOLDER.matcher(text);
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			String value = values.get(m.group(1));
			if (value == null) {
				throw new IllegalStateException("Неизвестная переменная шаблона: " + m.group(1));
			}
			m.appendReplacement(out, Matcher.quoteReplacement(value));
		}
		m.appendTail(out);
		return out.toString();
	}

	/** Усечение по кодовым точкам, как char_length в PostgreSQL. */
	public static String truncate(String s, int maxCodePoints) {
		if (s.codePointCount(0, s.length()) <= maxCodePoints) {
			return s;
		}
		return s.substring(0, s.offsetByCodePoints(0, maxCodePoints));
	}
}
