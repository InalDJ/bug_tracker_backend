package com.helpdesk.common.util;

/** Управляющие символы в пользовательском тексте. */
public final class TextRules {

	private static final int LINE_SEPARATOR = 0x2028;
	private static final int PARAGRAPH_SEPARATOR = 0x2029;

	private TextRules() {
	}

	public static boolean isSingleLine(String s) {
		return s == null || s.codePoints().noneMatch(TextRules::breaksSingleLine);
	}

	public static boolean isMultiLine(String s) {
		return s == null || s.codePoints()
				.noneMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t');
	}

	/** Управляющие символы и разделители строк заменяются пробелами. */
	public static String toSingleLine(String s) {
		if (s == null) {
			return null;
		}
		StringBuilder out = new StringBuilder(s.length());
		s.codePoints().forEach(c -> out.appendCodePoint(breaksSingleLine(c) ? ' ' : c));
		return out.toString();
	}

	private static boolean breaksSingleLine(int c) {
		return Character.isISOControl(c) || c == LINE_SEPARATOR || c == PARAGRAPH_SEPARATOR;
	}
}
