package com.greg.golf.ratelimit;

import java.io.IOException;
import java.util.List;

import com.greg.golf.error.RateLimitExceededException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-user limits. Runs after JwtRequestFilter, which sets the user id as the authentication name.
 */
@RequiredArgsConstructor
public class UserRateLimitFilter extends OncePerRequestFilter {

	private final RateLimitService rateLimitService;
	private final RateLimitResponseWriter responseWriter;

	@Override
	protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
			@NonNull FilterChain chain) throws ServletException, IOException {

		var authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.isAuthenticated()) {
			var userId = authentication.getName();
			try {
				rateLimitService.takeAll(policiesFor(RequestPaths.of(request)).stream()
						.map(policy -> policy.permit(userId, "user=" + userId)).toList());
			} catch (RateLimitExceededException e) {
				responseWriter.write(request, response, e);
				return;
			}
		}
		chain.doFilter(request, response);
	}

	static List<RateLimitPolicy> policiesFor(String path) {

		if (path.startsWith(RequestPaths.PZG)) {
			return List.of(RateLimitPolicy.PZG_USER);
		}
		if (path.equals("/rest/SearchForPlayer") || path.equals("/rest/SearchForCourse")) {
			return List.of(RateLimitPolicy.API_USER, RateLimitPolicy.SEARCH_USER);
		}
		return path.startsWith(RequestPaths.REST) ? List.of(RateLimitPolicy.API_USER) : List.of();
	}
}
