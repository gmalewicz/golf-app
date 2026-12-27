package com.greg.golf.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.greg.golf.configurationproperties.PzgConfig;
import com.greg.golf.error.PzgUpdateException;
import com.greg.golf.error.RateLimitExceededException;
import com.greg.golf.ratelimit.RateLimitService;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PzgGatewayServiceTest {

	private HttpServer server;
	private RateLimitService rateLimitService;
	private PzgGatewayService service;
	private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
	private final List<Integer> statuses = Collections.synchronizedList(new ArrayList<>());
	private volatile byte[] answer = "{\"a\":1}".getBytes();

	@BeforeEach
	void setUp() throws IOException {

		server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		server.createContext("/", exchange -> {
			calls.add(exchange.getRequestURI().toString());
			var status = statuses.isEmpty() ? 200 : statuses.removeFirst();
			exchange.sendResponseHeaders(status, answer.length);
			try (var out = exchange.getResponseBody()) {
				out.write(answer);
			}
		});
		server.start();

		// handicap updates are switched off, the gateway has to work anyway
		var config = new PzgConfig();
		config.setEnabled(false);
		config.setPublicUrl("http://localhost:" + server.getAddress().getPort());
		config.setTimeoutMs(1000);

		rateLimitService = mock(RateLimitService.class);
		service = new PzgGatewayService(config, rateLimitService, new SimpleMeterRegistry());
	}

	@AfterEach
	void tearDown() {
		server.stop(0);
	}

	@DisplayName("Should call the PZG resources used by the frontend")
	@Test
	void callsPzgResourcesTest() {

		assertArrayEquals(answer, service.getTournament(1));
		service.getLivescore(2, "stb_netto", 3);
		service.getScorecard(4);

		assertEquals(List.of("/api/_tournament/tournament/get_tournament?id=1",
				"/api/_tournament/livescore/get_livescore?id=2&format=stb_netto&classification=3",
				"/api/_tournament/scorecard/get_scorecard?player_id=4"), calls);
	}

	@DisplayName("Should answer the second request from the cache without using an outbound token")
	@Test
	void cachesAnswersTest() {

		service.getScorecard(1);
		service.getScorecard(1);

		assertEquals(1, calls.size());
		verify(rateLimitService, times(1)).takeWaiting(any(), any());
	}

	@DisplayName("Should retry one failure, using a token for each attempt")
	@Test
	void retriesOnceTest() {

		statuses.add(500);
		assertArrayEquals(answer, service.getScorecard(1));
		verify(rateLimitService, times(2)).takeWaiting(any(), any());
	}

	@DisplayName("Should return bad gateway after two failures and not cache them")
	@Test
	void failsAfterSecondAttemptTest() {

		statuses.addAll(List.of(500, 503));
		assertEquals(502, assertThrows(PzgUpdateException.class, () -> service.getScorecard(1)).getStatusCode().value());
		assertEquals(2, calls.size());
		assertArrayEquals(answer, service.getScorecard(1));
	}

	@DisplayName("Should not retry client errors or accept too large answers")
	@Test
	void rejectsUnusableAnswersTest() {

		statuses.add(404);
		assertThrows(PzgUpdateException.class, () -> service.getScorecard(1));
		assertEquals(1, calls.size());

		answer = new byte[PzgGatewayService.MAX_ANSWER_BYTES + 1];
		assertThrows(PzgUpdateException.class, () -> service.getScorecard(1));
	}

	@DisplayName("Should not call PZG with invalid parameters or without a free slot")
	@Test
	void doesNotCallPzgTest() {

		assertThrows(IllegalArgumentException.class, () -> service.getTournament(0));
		assertThrows(IllegalArgumentException.class, () -> service.getScorecard(-1));
		assertThrows(IllegalArgumentException.class, () -> service.getLivescore(1, "stb_netto&x=1", 0));
		assertThrows(IllegalArgumentException.class, () -> service.getLivescore(1, "stb_netto", -1));

		doThrow(new RateLimitExceededException(1)).when(rateLimitService).takeWaiting(any(), any());
		assertThrows(RateLimitExceededException.class, () -> service.getTournament(1));
		assertEquals(0, calls.size());
	}
}
