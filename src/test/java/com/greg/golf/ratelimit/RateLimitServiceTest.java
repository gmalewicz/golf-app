package com.greg.golf.ratelimit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import com.greg.golf.configurationproperties.RateLimitProperties;
import com.greg.golf.configurationproperties.RateLimitProperties.Mode;
import com.greg.golf.error.RateLimitExceededException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.FileSystemResource;

class RateLimitServiceTest {

	private final AtomicLong clock = new AtomicLong();
	private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

	static RateLimitProperties properties(Mode mode, Object... policyCapacityPeriod) {

		var properties = new RateLimitProperties();
		properties.setMode(mode);
		for (int i = 0; i < policyCapacityPeriod.length; i += 3) {
			var limit = new RateLimitProperties.Limit();
			limit.setCapacity((Integer) policyCapacityPeriod[i + 1]);
			limit.setPeriod((Duration) policyCapacityPeriod[i + 2]);
			properties.getPolicies()
					.computeIfAbsent(((RateLimitPolicy) policyCapacityPeriod[i]).getId(),
							id -> new RateLimitProperties.Policy())
					.getLimits().add(limit);
		}
		return properties;
	}

	private RateLimitService service(RateLimitProperties properties) {
		return new RateLimitService(properties, meterRegistry, clock::get);
	}

	private double rejected() {
		return meterRegistry.find("ratelimit.rejected").counters().stream().mapToDouble(Counter::count).sum();
	}

	@DisplayName("Should reject above the limit with the waiting time and accept again after it")
	@Test
	void rejectsAboveLimitAndRefillsTest() {

		var service = service(properties(Mode.ENFORCE, RateLimitPolicy.LOGIN_IP_NICK, 5, Duration.ofMinutes(15)));
		var permits = List.of(RateLimitPolicy.LOGIN_IP_NICK.permit("a", "ip=a"));

		for (int i = 0; i < 5; i++) {
			service.takeAll(permits);
		}
		var ex = assertThrows(RateLimitExceededException.class, () -> service.takeAll(permits));
		assertEquals(180, ex.getRetryAfterSeconds());
		assertDoesNotThrow(() -> service.takeAll(List.of(RateLimitPolicy.LOGIN_IP_NICK.permit("b", "ip=b"))));

		clock.addAndGet(Duration.ofSeconds(ex.getRetryAfterSeconds()).toNanos());
		assertDoesNotThrow(() -> service.takeAll(permits));
		assertThrows(RateLimitExceededException.class, () -> service.takeAll(permits));
	}

	@DisplayName("Should return tokens already taken when a later policy rejects")
	@Test
	void takesAllOrNothingTest() {

		var service = service(properties(Mode.ENFORCE, RateLimitPolicy.EMAIL_USER, 2, Duration.ofHours(1),
				RateLimitPolicy.EMAIL_GLOBAL, 10, Duration.ofDays(1)));
		var user = RateLimitPolicy.EMAIL_USER.permit("1", "user=1");

		var tooMany = List.of(user, RateLimitPolicy.EMAIL_GLOBAL.permit("all", "user=1", 11));
		var ex = assertThrows(RateLimitExceededException.class, () -> service.takeAll(tooMany));
		assertTrue(ex.getRetryAfterSeconds() <= Duration.ofDays(1).toSeconds());

		assertDoesNotThrow(() -> service.takeAll(List.of(user, user)));
	}

	@DisplayName("Should count but not reject in shadow mode")
	@Test
	void shadowModeDoesNotRejectTest() {

		var service = service(properties(Mode.SHADOW, RateLimitPolicy.API_IP, 1, Duration.ofMinutes(1)));
		var permits = List.of(RateLimitPolicy.API_IP.permit("a", "ip=a"));

		assertEquals(1, service.takeAll(permits).size());
		assertEquals(0, service.takeAll(permits).size());
		assertEquals(1, rejected());
	}

	@DisplayName("Should never reject WebSocket scores, even when enforced")
	@Test
	void webSocketPolicyOnlyLogsTest() {

		var service = service(properties(Mode.ENFORCE, RateLimitPolicy.WS_USER, 1, Duration.ofMinutes(1)));
		var permits = List.of(RateLimitPolicy.WS_USER.permit("1", "user=1"));

		service.takeAll(permits);
		assertDoesNotThrow(() -> service.takeAll(permits));
		assertEquals(1, rejected());
	}

	@DisplayName("Should wait for a token and give up when it is not available in time")
	@Test
	void takeWaitingTest() {

		var properties = properties(Mode.ENFORCE, RateLimitPolicy.PZG_OUTBOUND, 1, Duration.ofMillis(200));
		var service = new RateLimitService(properties, meterRegistry);
		var permit = RateLimitPolicy.PZG_OUTBOUND.permit("all", "target=pzg");

		service.takeWaiting(permit, Duration.ofSeconds(5));
		var start = System.nanoTime();
		service.takeWaiting(permit, Duration.ofSeconds(5));
		assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() >= 100);

		var tooShort = Duration.ofMillis(1);
		assertThrows(RateLimitExceededException.class, () -> service.takeWaiting(permit, tooShort));
	}

	@DisplayName("Should configure every policy in application.yml and accept overrides from the ConfigMap")
	@Test
	void applicationConfigurationTest() throws Exception {

		var environment = new StandardEnvironment();
		new YamlPropertySourceLoader()
				.load("application", new FileSystemResource(Path.of("src/main/resources/application.yml")))
				.forEach(environment.getPropertySources()::addLast);
		// Kubernetes passes the ConfigMap entries as environment variables with exactly these names
		environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource("test-systemEnvironment",
				Map.of("rate-limit.policies.login-ip-nick.mode", "ENFORCE")));

		var properties = Binder.get(environment).bind("rate-limit", RateLimitProperties.class).get();

		assertEquals(Mode.SHADOW, properties.getMode());
		assertEquals(RateLimitPolicy.values().length, properties.getPolicies().size());
		for (var policy : RateLimitPolicy.values()) {
			assertTrue(!properties.getPolicies().get(policy.getId()).getLimits().isEmpty(), policy.getId());
		}
		assertEquals(Mode.ENFORCE, properties.getPolicies().get("login-ip-nick").getMode());

		var service = service(properties);
		var permits = List.of(RateLimitPolicy.LOGIN_IP_NICK.permit("a", "ip=a", 5));
		service.takeAll(permits);
		assertThrows(RateLimitExceededException.class, () -> service.takeAll(permits));
	}
}
