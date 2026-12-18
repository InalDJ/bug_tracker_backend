package com.helpdesk.common.util;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

public final class RuCollation {

	private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("ru"));

	// Порядок строк по правилам русского языка
	public static final Comparator<String> ORDER = COLLATOR::compare;

	private RuCollation() {
	}
}
