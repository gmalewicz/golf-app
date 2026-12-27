package com.greg.golf.service;

import java.net.URI;
import java.time.Duration;
import java.util.Set;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.greg.golf.configurationproperties.PzgConfig;
import com.greg.golf.error.PzgUpdateException;
import com.greg.golf.error.RateLimitExceededException;
import com.greg.golf.ratelimit.RateLimitPolicy;
import com.greg.golf.ratelimit.RateLimitService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Reads public tournament data from PZG for logged-in users. Answers are cached and outgoing calls are limited,
 * because PZG sees the calls of all users coming from one address. Independent of pzg.enabled, which controls
 * handicap updates only.
 */
@Slf4j
@Service
public class PzgGatewayService {

	static final int MAX_ANSWER_BYTES = 1024 * 1024;
	private static final long MAX_CACHE_BYTES = 20L * 1024 * 1024;
	private static final Duration CACHE_LIFETIME = Duration.ofSeconds(60);
	private static final Duration MAX_WAIT = Duration.ofSeconds(5);
	private static final int MAX_ATTEMPTS = 2;
	private static final long RETRY_DELAY_MS = 500;
	private static final Set<String> FORMATS = Set.of("stb_netto", "sp_brutto");

	private final PzgConfig pzgConfig;
	private final RateLimitService rateLimitService;
	private final MeterRegistry meterRegistry;
	private final RestClient restClient;
	private final Cache<String, byte[]> cache = CacheBuilder.newBuilder().expireAfterWrite(CACHE_LIFETIME)
			.maximumWeight(MAX_CACHE_BYTES).weigher((String path, byte[] body) -> path.length() + body.length).build();

	private static class TransientPzgException extends RuntimeException {
		TransientPzgException(String message) {
			super(message);
		}
	}

	public PzgGatewayService(PzgConfig pzgConfig, RateLimitService rateLimitService, MeterRegistry meterRegistry) {

		this.pzgConfig = pzgConfig;
		this.rateLimitService = rateLimitService;
		this.meterRegistry = meterRegistry;

		var requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(pzgConfig.getTimeoutMs());
		requestFactory.setReadTimeout(pzgConfig.getTimeoutMs());
		this.restClient = RestClient.builder().requestFactory(requestFactory).build();
	}

	public byte[] getTournament(long id) {
		return get("/api/_tournament/tournament/get_tournament?id=" + positive(id));
	}

	public byte[] getLivescore(long id, String format, long classification) {

		if (!FORMATS.contains(format) || classification < 0) {
			throw new IllegalArgumentException("Unsupported livescore format or classification");
		}
		return get("/api/_tournament/livescore/get_livescore?id=" + positive(id) + "&format=" + format
				+ "&classification=" + classification);
	}

	public byte[] getScorecard(long playerId) {
		return get("/api/_tournament/scorecard/get_scorecard?player_id=" + positive(playerId));
	}

	private static long positive(long id) {

		if (id <= 0) {
			throw new IllegalArgumentException("PZG id must be positive");
		}
		return id;
	}

	private byte[] get(String path) {

		var cached = cache.getIfPresent(path);
		if (cached != null) {
			count("cache");
			return cached;
		}

		try {
			var body = callWithRetry(path);
			cache.put(path, body);
			count("success");
			return body;
		} catch (RateLimitExceededException e) {
			count("limited");
			throw e;
		} catch (PzgUpdateException e) {
			count("failure");
			throw e;
		}
	}

	private byte[] callWithRetry(String path) {

		for (int attempt = 1;; attempt++) {
			waitForSlot();
			try {
				return call(path);
			} catch (TransientPzgException | ResourceAccessException e) {
				log.warn("PZG call {} failed, attempt {} of {}: {}", path, attempt, MAX_ATTEMPTS, e.getMessage());
				if (attempt == MAX_ATTEMPTS) {
					throw pzgError();
				}
				pause();
			}
		}
	}

	private void waitForSlot() {

		var sample = Timer.start(meterRegistry);
		try {
			rateLimitService.takeWaiting(RateLimitPolicy.PZG_OUTBOUND.permit("all", "target=pzg"), MAX_WAIT);
		} finally {
			sample.stop(meterRegistry.timer("pzg.outbound.wait"));
		}
	}

	private byte[] call(String path) {

		return restClient.get().uri(URI.create(pzgConfig.getPublicUrl() + path)).exchange((request, response) -> {
			var status = response.getStatusCode();
			if (status.is5xxServerError()) {
				throw new TransientPzgException("status " + status.value());
			}
			if (!status.is2xxSuccessful()) {
				log.warn("PZG call {} answered with status {}", path, status.value());
				throw pzgError();
			}
			var body = response.getBody().readNBytes(MAX_ANSWER_BYTES + 1);
			if (body.length > MAX_ANSWER_BYTES) {
				log.warn("PZG answer for {} is larger than {} bytes", path, MAX_ANSWER_BYTES);
				throw pzgError();
			}
			return body;
		});
	}

	private static void pause() {

		try {
			Thread.sleep(RETRY_DELAY_MS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw pzgError();
		}
	}

	private static PzgUpdateException pzgError() {
		return new PzgUpdateException(HttpStatus.BAD_GATEWAY, "PZG service error");
	}

	private void count(String result) {
		meterRegistry.counter("pzg.requests", "result", result).increment();
	}
}
