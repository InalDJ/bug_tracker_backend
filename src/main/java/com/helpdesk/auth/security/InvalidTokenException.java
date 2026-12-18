package com.helpdesk.auth.security;

public class InvalidTokenException extends RuntimeException {

	private final boolean expired;
	private final String username;

	public InvalidTokenException(boolean expired, String username) {
		this.expired = expired;
		this.username = username;
	}

	public boolean expired() {
		return expired;
	}

	public String username() {
		return username;
	}
}
