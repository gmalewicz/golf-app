package com.greg.golf.ratelimit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import com.greg.golf.ratelimit.RateLimitPolicy.Permit;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;

/**
 * Limits failed logins. Tokens are taken before the password check and returned after a success. Counting only after
 * a failure would let parallel requests through.
 */
@RequiredArgsConstructor
public class LoginRateLimiter {

	private final RateLimitService rateLimitService;
	private final ClientKeyResolver clientKeyResolver;

	public <T> T limit(HttpServletRequest request, String nick, Supplier<T> login) {

		var nickKey = nick.trim().toLowerCase(Locale.ROOT);
		var ip = clientKeyResolver.resolve(request);
		var subject = "ip=" + ip.orElse("unknown");

		var byIpAndNick = ip.map(address -> RateLimitPolicy.LOGIN_IP_NICK.permit(address + "|" + nickKey, subject));
		var permits = new ArrayList<Permit>(List.of(RateLimitPolicy.LOGIN_NICK.permit(nickKey, subject)));
		byIpAndNick.ifPresent(permits::add);
		var taken = rateLimitService.takeAll(permits);

		T result;
		try {
			result = login.get();
		} catch (BadCredentialsException e) {
			throw e;
		} catch (RuntimeException e) {
			rateLimitService.refund(taken);
			throw e;
		}

		// login-nick is only refunded: a reset would give an attacker new guesses after each login of the real player
		rateLimitService.refund(taken);
		byIpAndNick.ifPresent(rateLimitService::reset);
		return result;
	}
}
