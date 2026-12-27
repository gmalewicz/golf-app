package com.greg.golf.ratelimit;

import java.io.IOException;
import java.util.List;

import com.greg.golf.configurationproperties.Oauth2Config;
import com.greg.golf.error.RateLimitExceededException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-IP limits. Runs before authentication, so a flood is stopped before any database access.
 */
@RequiredArgsConstructor
public class IpRateLimitFilter extends OncePerRequestFilter {

	private final RateLimitService rateLimitService;
	private final ClientKeyResolver clientKeyResolver;
	private final RateLimitResponseWriter responseWriter;
	private final Oauth2Config oauth2Config;

	@Override
	protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
			@NonNull FilterChain chain) throws ServletException, IOException {

		var policy = policyFor(RequestPaths.of(request));
		if (policy != null) {
			var ip = clientKeyResolver.resolve(request);
			try {
				ip.ifPresent(address -> rateLimitService.takeAll(List.of(policy.permit(address, "ip=" + address))));
			} catch (RateLimitExceededException e) {
				if (policy == RateLimitPolicy.OAUTH_IP) {
					// social login is a page load, so the user has to land on a page
					response.sendRedirect(oauth2Config.getRedirect() + "?error=rateLimited");
				} else {
					responseWriter.write(request, response, e);
				}
				return;
			}
		}
		chain.doFilter(request, response);
	}

	static RateLimitPolicy policyFor(String path) {

		if (path.equals("/rest/Authenticate")) {
			return RateLimitPolicy.LOGIN_IP;
		}
		if (path.equals("/rest/AddPlayer")) {
			return RateLimitPolicy.REGISTER_IP;
		}
		if (path.startsWith("/rest/Refresh/")) {
			return RateLimitPolicy.REFRESH_IP;
		}
		if (path.startsWith("/oauth2/") || path.startsWith("/login/oauth2/")) {
			return RateLimitPolicy.OAUTH_IP;
		}
		// PZG requests have their own limits, see UserRateLimitFilter
		if (path.startsWith(RequestPaths.REST) && !path.startsWith(RequestPaths.PZG)) {
			return RateLimitPolicy.API_IP;
		}
		return null;
	}
}
