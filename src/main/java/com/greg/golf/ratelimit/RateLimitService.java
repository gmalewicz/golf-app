package com.greg.golf.ratelimit;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

import com.google.common.base.Ticker;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.greg.golf.configurationproperties.RateLimitProperties;
import com.greg.golf.configurationproperties.RateLimitProperties.Limit;
import com.greg.golf.configurationproperties.RateLimitProperties.Mode;
import com.greg.golf.error.RateLimitExceededException;
import com.greg.golf.ratelimit.RateLimitPolicy.Permit;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.TimeMeter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;

/**
 * In-memory token buckets, one bounded cache per policy so that filling one cannot evict entries of another.
 * The counters are per instance: move them to a shared store before running more than one replica.
 */
@Slf4j
public class RateLimitService {

	private static final int MAX_KEYS_PER_POLICY = 20_000;
	private static final Duration MIN_KEY_LIFETIME = Duration.ofMinutes(1);
	private static final Duration LOG_INTERVAL = Duration.ofMinutes(1);
	private static final long NANOS_PER_SECOND = 1_000_000_000L;

	private record PolicyBuckets(Mode mode, Duration longestPeriod, LoadingCache<String, Bucket> buckets) {
	}

	private final Map<RateLimitPolicy, PolicyBuckets> policies = new EnumMap<>(RateLimitPolicy.class);
	private final Cache<String, Boolean> recentlyLogged;
	private final MeterRegistry meterRegistry;
	private final LongSupplier nanoClock;

	public RateLimitService(RateLimitProperties properties, MeterRegistry meterRegistry) {
		this(properties, meterRegistry, System::nanoTime);
	}

	RateLimitService(RateLimitProperties properties, MeterRegistry meterRegistry, LongSupplier nanoClock) {

		this.meterRegistry = meterRegistry;
		this.nanoClock = nanoClock;
		this.recentlyLogged = CacheBuilder.newBuilder().ticker(ticker()).expireAfterWrite(LOG_INTERVAL)
				.maximumSize(MAX_KEYS_PER_POLICY).build();

		var unknown = new ArrayList<>(properties.getPolicies().keySet());
		for (var policy : RateLimitPolicy.values()) {
			unknown.remove(policy.getId());
			var configured = properties.getPolicies().get(policy.getId());
			if (configured != null && !configured.getLimits().isEmpty()) {
				var mode = configured.getMode() == null ? properties.getMode() : configured.getMode();
				if (policy.isLogOnly() && mode == Mode.ENFORCE) {
					log.warn("Rate limit policy {} can only log, using SHADOW", policy.getId());
					mode = Mode.SHADOW;
				}
				policies.put(policy, createBuckets(mode, configured.getLimits()));
				log.info("Rate limit policy {}: {}", policy.getId(), mode);
			}
		}
		if (!unknown.isEmpty()) {
			log.error("Unknown rate limit policies are ignored: {}", unknown);
		}
	}

	/**
	 * Takes the tokens of all permits or of none. Policies in shadow mode never reject.
	 *
	 * @return the permits that were really taken and can be refunded
	 * @throws RateLimitExceededException when an enforced policy does not have enough tokens
	 */
	public List<Permit> takeAll(List<Permit> permits) {

		var taken = new ArrayList<Permit>();
		for (var permit : permits) {
			var policy = policies.get(permit.policy());
			if (isActive(policy)) {
				var probe = bucket(policy, permit).tryConsumeAndReturnRemaining(permit.tokens());
				if (probe.isConsumed()) {
					taken.add(permit);
				} else {
					var retryAfter = reject(policy, permit, probe.getNanosToWaitForRefill());
					if (policy.mode() == Mode.ENFORCE) {
						refund(taken);
						throw new RateLimitExceededException(retryAfter);
					}
				}
			}
		}
		return taken;
	}

	/**
	 * Takes the tokens, waiting for them up to maxWait. Does not wait in shadow mode.
	 *
	 * @throws RateLimitExceededException when the policy is enforced and the tokens are not available in time
	 */
	public void takeWaiting(Permit permit, Duration maxWait) {

		var policy = policies.get(permit.policy());
		if (!isActive(policy)) {
			return;
		}
		if (policy.mode() == Mode.SHADOW) {
			takeAll(List.of(permit));
			return;
		}

		var bucket = bucket(policy, permit);
		try {
			if (bucket.asBlocking().tryConsume(permit.tokens(), maxWait)) {
				return;
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		throw new RateLimitExceededException(reject(policy, permit,
				bucket.estimateAbilityToConsume(permit.tokens()).getNanosToWaitForRefill()));
	}

	public void refund(Collection<Permit> taken) {
		taken.forEach(permit -> bucket(policies.get(permit.policy()), permit).addTokens(permit.tokens()));
	}

	public void reset(Permit permit) {

		var policy = policies.get(permit.policy());
		if (isActive(policy)) {
			bucket(policy, permit).reset();
		}
	}

	private static boolean isActive(PolicyBuckets policy) {
		return policy != null && policy.mode() != Mode.OFF;
	}

	private static Bucket bucket(PolicyBuckets policy, Permit permit) {
		return policy.buckets().getUnchecked(permit.key());
	}

	private long reject(PolicyBuckets policy, Permit permit, long nanosToWait) {

		var retryAfter = Math.clamp(Math.ceilDiv(nanosToWait, NANOS_PER_SECOND), 1L,
				Math.max(1L, policy.longestPeriod().toSeconds()));
		var id = permit.policy().getId();

		meterRegistry.counter("ratelimit.rejected", "policy", id, "mode", policy.mode().name()).increment();
		if (recentlyLogged.asMap().putIfAbsent(id + "|" + permit.key(), Boolean.TRUE) == null) {
			log.warn("rate_limit_rejected policy={} mode={} {} retryAfter={}s", id, policy.mode(), permit.subject(),
					retryAfter);
		}
		return retryAfter;
	}

	private PolicyBuckets createBuckets(Mode mode, List<Limit> limits) {

		var bandwidths = new ArrayList<Bandwidth>();
		var longestPeriod = Duration.ZERO;
		var lifetime = MIN_KEY_LIFETIME;

		for (var limit : limits) {
			bandwidths.add(Bandwidth.builder().capacity(limit.getCapacity())
					.refillGreedy(limit.refillOrCapacity(), limit.getPeriod()).build());
			longestPeriod = max(longestPeriod, limit.getPeriod());
			// a bucket untouched for that long is full again, so dropping it changes nothing
			var timeToFull = limit.getPeriod().multipliedBy(limit.getCapacity()).dividedBy(limit.refillOrCapacity());
			lifetime = max(lifetime, timeToFull);
		}

		LoadingCache<String, Bucket> buckets = CacheBuilder.newBuilder().ticker(ticker())
				.maximumSize(MAX_KEYS_PER_POLICY).expireAfterAccess(lifetime)
				.build(new CacheLoader<>() {
					@Override
					public Bucket load(String key) {
						return newBucket(bandwidths);
					}
				});
		return new PolicyBuckets(mode, longestPeriod, buckets);
	}

	private Bucket newBucket(List<Bandwidth> bandwidths) {

		var builder = Bucket.builder().withCustomTimePrecision(new TimeMeter() {
			@Override
			public long currentTimeNanos() {
				return nanoClock.getAsLong();
			}

			@Override
			public boolean isWallClockBased() {
				return false;
			}
		});
		bandwidths.forEach(builder::addLimit);
		return builder.build();
	}

	private Ticker ticker() {
		return new Ticker() {
			@Override
			public long read() {
				return nanoClock.getAsLong();
			}
		};
	}

	private static Duration max(Duration a, Duration b) {
		return a.compareTo(b) >= 0 ? a : b;
	}
}
