package com.greg.golf.ratelimit;

import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

final class RequestPaths {

	static final String REST = "/rest/";
	static final String PZG = "/rest/Pzg";

	private RequestPaths() {
	}

	// Decoded path, like the one controllers are matched against. With the raw request URI, a request to
	// /rest/%41uthenticate would reach the login endpoint but not its limit.
	static String of(HttpServletRequest request) {
		return Objects.toString(request.getServletPath(), "") + Objects.toString(request.getPathInfo(), "");
	}
}
