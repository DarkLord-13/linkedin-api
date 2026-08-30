package com.tross.linkedin_api.exception;

import java.time.Instant;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
	}

	@ExceptionHandler(LinkedInNotFoundException.class)
	public ResponseEntity<Map<String, Object>> handleNotFound(LinkedInNotFoundException ex, HttpServletRequest request) {
		return build(HttpStatus.NOT_FOUND, ex.getMessage(), request);
	}

	@ExceptionHandler(LinkedInUnauthorizedException.class)
	public ResponseEntity<Map<String, Object>> handleUnauthorized(LinkedInUnauthorizedException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_GATEWAY, ex.getMessage(), request);
	}

	@ExceptionHandler(LinkedInTooManyRequestsException.class)
	public ResponseEntity<Map<String, Object>> handleRateLimit(LinkedInTooManyRequestsException ex, HttpServletRequest request) {
		return build(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), request);
	}

	@ExceptionHandler(LinkedInClientException.class)
	public ResponseEntity<Map<String, Object>> handleUpstream(LinkedInClientException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_GATEWAY, ex.getMessage(), request);
	}

	private ResponseEntity<Map<String, Object>> build(HttpStatus status, String message, HttpServletRequest request) {
		return ResponseEntity.status(status).body(Map.of(
			"timestamp", Instant.now().toString(),
			"status", status.value(),
			"error", status.getReasonPhrase(),
			"message", message,
			"path", request.getRequestURI()
		));
	}
}

