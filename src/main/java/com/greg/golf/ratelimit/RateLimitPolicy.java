package com.greg.golf.ratelimit;

import lombok.Getter;

@Getter
public enum RateLimitPolicy {

	LOGIN_IP("login-ip"),
	LOGIN_IP_NICK("login-ip-nick"),
	LOGIN_NICK("login-nick"),
	REGISTER_IP("register-ip"),
	OAUTH_IP("oauth-ip"),
	REFRESH_IP("refresh-ip"),
	API_IP("api-ip"),
	API_USER("api-user"),
	SEARCH_USER("search-user"),
	EMAIL_USER("email-user"),
	EMAIL_GLOBAL("email-global"),
	PZG_USER("pzg-user"),
	PZG_OUTBOUND("pzg-outbound"),
	// the client never resends a rejected score, so this policy must not block even when ENFORCE is configured
	WS_USER("ws-user", true);

	// name of the policy in the rate-limit.policies configuration
	private final String id;

	private final boolean logOnly;

	RateLimitPolicy(String id) {
		this(id, false);
	}

	RateLimitPolicy(String id, boolean logOnly) {
		this.id = id;
		this.logOnly = logOnly;
	}

	public Permit permit(String key, String subject) {
		return permit(key, subject, 1);
	}

	public Permit permit(String key, String subject, long tokens) {
		return new Permit(this, key, subject, tokens);
	}

	/**
	 * Tokens requested from one bucket of the policy.
	 *
	 * @param key     identifies the bucket, may contain a nickname and must never be logged
	 * @param subject IP or user id written to the log when the request is rejected
	 */
	public record Permit(RateLimitPolicy policy, String key, String subject, long tokens) {
	}
}
