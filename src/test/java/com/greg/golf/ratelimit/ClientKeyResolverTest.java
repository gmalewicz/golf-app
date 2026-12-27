package com.greg.golf.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientKeyResolverTest {

	@DisplayName("Should use the public address, grouping IPv6 by network")
	@ParameterizedTest
	@CsvSource({
			"203.0.113.7, 203.0.113.7",
			"100.128.0.1, 100.128.0.1",
			"172.32.0.1, 172.32.0.1",
			"::ffff:203.0.113.7, 203.0.113.7",
			"2001:db8:1:2:3:4:5:6, 2001:db8:1:2::/64",
			"2001:db8:1:2:ffff::1, 2001:db8:1:2::/64" })
	void publicAddressTest(String address, String key) {
		assertEquals(Optional.of(key), ClientKeyResolver.toKey(address));
	}

	@DisplayName("Should not use private or invalid addresses")
	@ParameterizedTest
	@ValueSource(strings = { "10.244.0.5", "172.16.0.1", "192.168.1.1", "127.0.0.1", "169.254.1.1", "100.64.0.1",
			"100.127.255.255", "::1", "fe80::1%eth0", "fd00::1", "::ffff:10.0.0.1", "unknown", "" })
	void unusableAddressTest(String address) {
		assertEquals(Optional.empty(), ClientKeyResolver.toKey(address));
	}

	@DisplayName("Should count an unresolved address once per request")
	@Test
	void countsUnresolvedOncePerRequestTest() {

		var registry = new SimpleMeterRegistry();
		var resolver = new ClientKeyResolver(registry);
		var request = new MockHttpServletRequest();
		request.setRemoteAddr("10.0.0.1");

		resolver.resolve(request);
		resolver.resolve(request);

		assertEquals(1, registry.counter("ratelimit.ip.unresolved").count());
	}
}
