package com.greg.golf.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

import com.greg.golf.util.GolfPostgresqlContainer;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the real Tomcat and security filter chain, because the limits depend on the filter order and on the way
 * Tomcat reads X-Forwarded-For. The test client plays the role of the trusted Apache proxy.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
		"server.forward-headers-strategy=native",
		"rate-limit.mode=ENFORCE",
		"rate-limit.policies.login-ip.limits[0].capacity=8",
		"rate-limit.policies.login-ip.limits[0].period=10h",
		"rate-limit.policies.login-ip-nick.limits[0].capacity=5",
		"rate-limit.policies.login-ip-nick.limits[0].period=15m",
		"rate-limit.policies.oauth-ip.limits[0].capacity=1",
		"rate-limit.policies.oauth-ip.limits[0].period=10h",
		"rate-limit.policies.pzg-user.limits[0].capacity=1",
		"rate-limit.policies.pzg-user.limits[0].period=10h" })
@Testcontainers
class RateLimitIntegrationTest {

	private static final String PZG_ANSWER = "{\"tournament\":{\"name\":\"Zażółć\"}}";

	@Container
	public static GolfPostgresqlContainer postgreSQLContainer = GolfPostgresqlContainer.getInstance();

	private static HttpServer pzg;

	private final HttpClient client = HttpClient.newHttpClient();

	@Value("${local.server.port}")
	private int port;

	@DynamicPropertySource
	static void pzgUrl(DynamicPropertyRegistry registry) throws IOException {

		pzg = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		pzg.createContext("/api/_tournament/tournament/get_tournament", exchange -> {
			var body = PZG_ANSWER.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, body.length);
			try (var out = exchange.getResponseBody()) {
				out.write(body);
			}
		});
		pzg.start();
		registry.add("pzg.publicUrl", () -> "http://localhost:" + pzg.getAddress().getPort());
	}

	@AfterAll
	static void stopPzg() {
		pzg.stop(0);
	}

	private HttpRequest.Builder request(String path, String forwardedFor) {
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.header("X-Forwarded-For", forwardedFor).header("Accept-Language", "en");
	}

	private HttpResponse<String> login(String path, String forwardedFor, String nick, String password)
			throws Exception {

		var body = "{\"nick\":\"" + nick + "\",\"password\":\"" + password + "\"}";
		return client.send(request(path, forwardedFor).header("Content-Type", "application/json")
				.POST(BodyPublishers.ofString(body)).build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> get(String path, String forwardedFor, String cookies) throws Exception {

		var request = request(path, forwardedFor);
		if (cookies != null) {
			request.header("Cookie", cookies);
		}
		return client.send(request.build(), BodyHandlers.ofString());
	}

	@DisplayName("Should block the sixth wrong password also when the client forges X-Forwarded-For")
	@Test
	void forgedHeaderDoesNotBypassLoginLimitTest() throws Exception {

		for (int i = 0; i < 5; i++) {
			assertEquals(401, login("/rest/Authenticate", "1.2.3." + i + ", 203.0.113.7", "golfer", "wrong").statusCode());
		}
		var response = login("/rest/Authenticate", "1.2.3.99, 203.0.113.7", "golfer", "wrong");

		assertEquals(429, response.statusCode());
		assertTrue(Integer.parseInt(response.headers().firstValue("Retry-After").orElseThrow()) > 0);
		assertTrue(response.body().contains("\"error\":\"37\"") && response.body().contains("Too many requests"),
				response.body());
		assertEquals(200, login("/rest/Authenticate", "203.0.113.8", "golfer", "welcome").statusCode());
	}

	@DisplayName("Should count an encoded login path towards the login limit")
	@Test
	void encodedPathDoesNotBypassLoginLimitTest() throws Exception {

		for (int i = 0; i < 8; i++) {
			login("/rest/%41uthenticate", "203.0.113.20", "nobody" + i, "wrong");
		}
		assertEquals(429, login("/rest/Authenticate", "203.0.113.20", "nobody", "wrong").statusCode());
	}

	@DisplayName("Should send a blocked social login back to the login page")
	@Test
	void socialLoginLimitTest() throws Exception {

		var allowed = get("/oauth2/authorization/google", "203.0.113.30", null);
		assertTrue(allowed.headers().firstValue("Location").orElseThrow().contains("accounts.google.com"));

		var blocked = get("/oauth2/authorization/google", "203.0.113.30", null);
		assertEquals(302, blocked.statusCode());
		assertTrue(blocked.headers().firstValue("Location").orElseThrow().endsWith("/login?error=rateLimited"));
	}

	@DisplayName("Should return PZG data unchanged to logged-in users only and within their limit")
	@Test
	void pzgGatewayTest() throws Exception {

		assertEquals(401, get("/rest/PzgTournament/12345", "203.0.113.40", null).statusCode());

		var cookies = login("/rest/Authenticate", "203.0.113.40", "golfer", "welcome").headers()
				.allValues("Set-Cookie").stream().map(cookie -> cookie.split(";")[0])
				.collect(Collectors.joining("; "));

		var response = get("/rest/PzgTournament/12345", "203.0.113.40", cookies);
		assertEquals(200, response.statusCode());
		assertEquals(PZG_ANSWER, response.body());

		assertEquals(429, get("/rest/PzgTournament/12345", "203.0.113.40", cookies).statusCode());
	}
}
