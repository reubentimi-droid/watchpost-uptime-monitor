package com.example.demo.exception;

import org.springframework.http.HttpStatus;

/**
 * An expected failure with a message that is safe to show the user.
 */
public class ApiException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final HttpStatus status;

	public ApiException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus getStatus() {
		return this.status;
	}
}
