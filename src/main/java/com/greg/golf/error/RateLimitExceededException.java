package com.greg.golf.error;

import lombok.Getter;

@Getter
public class RateLimitExceededException extends RuntimeException {

	private final long retryAfterSeconds;

	public RateLimitExceededException(long retryAfterSeconds) {
		super("Rate limit exceeded");
		this.retryAfterSeconds = retryAfterSeconds;
	}
}
