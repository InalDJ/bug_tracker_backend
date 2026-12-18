package com.helpdesk.user.service;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

@Component
public class TemporaryPasswordGenerator {

	private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz";
	private static final String DIGITS = "23456789";
	private static final String ALL = LETTERS + DIGITS;
	private static final int LENGTH = 12;

	private final SecureRandom secureRandom = new SecureRandom();

	public String generate() {
		char[] chars = new char[LENGTH];
		chars[0] = pick(LETTERS);
		chars[1] = pick(DIGITS);
		for (int i = 2; i < LENGTH; i++) {
			chars[i] = pick(ALL);
		}
		// Перемешивание Фишера-Йетса
		for (int i = LENGTH - 1; i > 0; i--) {
			int j = secureRandom.nextInt(i + 1);
			char swap = chars[i];
			chars[i] = chars[j];
			chars[j] = swap;
		}
		return new String(chars);
	}

	private char pick(String alphabet) {
		return alphabet.charAt(secureRandom.nextInt(alphabet.length()));
	}
}
