package com.tross.linkedin_api.exception;

public class LinkedInTooManyRequestsException extends RuntimeException {
	public LinkedInTooManyRequestsException(String message) {
		super(message);
	}
}

