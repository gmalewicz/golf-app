package com.greg.golf.ratelimit;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import com.google.common.net.InetAddresses;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

/**
 * Finds the IP used as the key of per-IP limits. A private address means that the load balancer does not pass on the
 * real client IP. All users would then share one limit, so no key is returned and per-IP limits are skipped.
 */
@Slf4j
public class ClientKeyResolver {

	private static final String RESOLVED_ATTRIBUTE = ClientKeyResolver.class.getName() + ".resolved";
	private static final long WARN_INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(1);

	private final Counter unresolved;
	private final AtomicLong lastWarning = new AtomicLong(System.nanoTime() - WARN_INTERVAL_NANOS);

	public ClientKeyResolver(MeterRegistry meterRegistry) {
		this.unresolved = meterRegistry.counter("ratelimit.ip.unresolved");
	}

	public Optional<String> resolve(HttpServletRequest request) {

		// an empty string marks an address already found to be unusable, so that it is counted once per request
		if (request.getAttribute(RESOLVED_ATTRIBUTE) instanceof String known) {
			return known.isEmpty() ? Optional.empty() : Optional.of(known);
		}

		var key = toKey(request.getRemoteAddr());
		request.setAttribute(RESOLVED_ATTRIBUTE, key.orElse(""));
		if (key.isEmpty()) {
			unresolved.increment();
			warn(request.getRemoteAddr());
		}
		return key;
	}

	static Optional<String> toKey(String remoteAddr) {

		if (remoteAddr == null) {
			return Optional.empty();
		}
		var zone = remoteAddr.indexOf('%');
		var literal = zone < 0 ? remoteAddr : remoteAddr.substring(0, zone);
		if (!InetAddresses.isInetAddress(literal)) {
			return Optional.empty();
		}

		var address = InetAddresses.forString(literal);
		if (isPrivate(address)) {
			return Optional.empty();
		}
		return Optional.of(address instanceof Inet6Address ? network64(address) : address.getHostAddress());
	}

	private static boolean isPrivate(InetAddress address) {

		var bytes = address.getAddress();
		var carrierGradeNat = bytes.length == 4 && (bytes[0] & 0xff) == 100 && (bytes[1] & 0xc0) == 64;
		var uniqueLocal = bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;

		return address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
				|| address.isSiteLocalAddress() || carrierGradeNat || uniqueLocal;
	}

	// one customer usually gets a whole /64, so a single IPv6 address is useless as a key
	private static String network64(InetAddress address) {

		var bytes = address.getAddress();
		var key = new StringBuilder();
		for (int i = 0; i < 8; i += 2) {
			key.append(Integer.toHexString(((bytes[i] & 0xff) << 8) | (bytes[i + 1] & 0xff))).append(':');
		}
		return key.append(":/64").toString();
	}

	private void warn(String remoteAddr) {

		var now = System.nanoTime();
		var last = lastWarning.get();
		if (now - last >= WARN_INTERVAL_NANOS && lastWarning.compareAndSet(last, now)) {
			log.warn("client_ip_unresolved address={} - per-IP limits are skipped", remoteAddr);
		}
	}
}
