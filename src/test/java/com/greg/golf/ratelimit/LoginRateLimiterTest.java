package com.greg.golf.ratelimit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import com.greg.golf.configurationproperties.RateLimitProperties.Mode;
import com.greg.golf.error.RateLimitExceededException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.BadCredentialsException;

class LoginRateLimiterTest {

	private static final String IP = "203.0.113.7";

	private LoginRateLimiter limiter;
	private final AtomicInteger passwordChecks = new AtomicInteger();

	@BeforeEach
	void setUp() {

		var registry = new SimpleMeterRegistry();
		var properties = RateLimitServiceTest.properties(Mode.ENFORCE,
				RateLimitPolicy.LOGIN_IP_NICK, 5, Duration.ofHours(10),
				RateLimitPolicy.LOGIN_NICK, 8, Duration.ofHours(10));
		limiter = new LoginRateLimiter(new RateLimitService(properties, registry), new ClientKeyResolver(registry));
	}

	private static MockHttpServletRequest from(String ip) {
		var request = new MockHttpServletRequest();
		request.setRemoteAddr(ip);
		return request;
	}

	private void failedLogin(String ip, String nick) {
		var request = from(ip);
		Supplier<String> login = () -> {
			passwordChecks.incrementAndGet();
			throw new BadCredentialsException("");
		};
		assertThrows(BadCredentialsException.class, () -> limiter.limit(request, nick, login));
	}

	private void blocked(String ip, String nick) {
		var request = from(ip);
		assertThrows(RateLimitExceededException.class,
				() -> limiter.limit(request, nick, passwordChecks::incrementAndGet));
	}

	@DisplayName("Should block after five failures for the same IP and nickname only")
	@Test
	void blocksIpAndNickTest() {

		for (var nick : new String[] { "golfer", "GOLFER", " golfer", "Golfer ", "golfer" }) {
			failedLogin(IP, nick);
		}
		blocked(IP, "golfer");
		assertEquals(5, passwordChecks.get());

		assertDoesNotThrow(() -> limiter.limit(from(IP), "other", () -> "ok"));
		assertDoesNotThrow(() -> limiter.limit(from("203.0.113.8"), "golfer", () -> "ok"));
	}

	@DisplayName("Should forget failures of the IP but not of the nickname after a successful login")
	@Test
	void successResetsOnlyIpAndNickTest() {

		for (int i = 0; i < 4; i++) {
			failedLogin(IP, "golfer");
		}
		limiter.limit(from(IP), "golfer", () -> "ok");

		for (int i = 0; i < 4; i++) {
			failedLogin(IP, "golfer");
		}
		// eight failures for the nickname in total, so another address is blocked as well
		blocked("203.0.113.8", "golfer");
	}

	@DisplayName("Should not count technical errors as failed logins")
	@Test
	void technicalErrorIsRefundedTest() {

		var request = from(IP);
		Supplier<String> login = () -> {
			throw new IllegalStateException();
		};
		for (int i = 0; i < 20; i++) {
			assertThrows(IllegalStateException.class, () -> limiter.limit(request, "golfer", login));
		}
		assertDoesNotThrow(() -> limiter.limit(from(IP), "golfer", () -> "ok"));
	}

	@DisplayName("Should use only the nickname limit when the client IP is unknown")
	@Test
	void privateAddressUsesOnlyNickTest() {

		for (int i = 0; i < 8; i++) {
			failedLogin("10.244.0.5", "golfer");
		}
		blocked("10.244.0.5", "golfer");
		assertDoesNotThrow(() -> limiter.limit(from("10.244.0.5"), "other", () -> "ok"));
	}

	@DisplayName("Should check at most five passwords for twenty parallel attempts")
	@Test
	void parallelAttemptsTest() throws Exception {

		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(20)) {
			for (int i = 0; i < 20; i++) {
				executor.submit(() -> {
					start.await();
					return limiter.limit(from(IP), "golfer", () -> {
						passwordChecks.incrementAndGet();
						throw new BadCredentialsException("");
					});
				});
			}
			start.countDown();
			executor.shutdown();
			assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
		}
		assertEquals(5, passwordChecks.get());
	}
}
