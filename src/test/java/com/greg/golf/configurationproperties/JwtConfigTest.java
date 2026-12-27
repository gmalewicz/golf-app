package com.greg.golf.configurationproperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;

class JwtConfigTest {

	private static final String KEY = "k".repeat(64);
	private static final String SHORT_KEY = "too-short-key";

	@Configuration
	@EnableConfigurationProperties(JwtConfig.class)
	static class TestConfiguration {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(TestConfiguration.class);

	@DisplayName("Should not start without keys")
	@Test
	void missingKeysTest() {
		runner.run(context -> assertNotNull(context.getStartupFailure()));
		runner.withPropertyValues("jwt.secret=" + KEY).run(context -> assertNotNull(context.getStartupFailure()));
	}

	@DisplayName("Should not start with a short key and not reveal it")
	@Test
	void shortKeyTest() {
		runner.withPropertyValues("jwt.secret=" + KEY, "jwt.refresh=" + SHORT_KEY).run(context -> {
			Throwable failure = context.getStartupFailure();
			assertNotNull(failure);
			for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
				assertFalse(String.valueOf(cause.getMessage()).contains(SHORT_KEY));
			}
		});
	}

	@DisplayName("Should start with two valid keys")
	@Test
	void validKeysTest() {
		runner.withPropertyValues("jwt.secret=" + KEY, "jwt.refresh=" + KEY)
				.run(context -> assertNull(context.getStartupFailure()));
	}

	@DisplayName("Should have default keys only in the dev profile")
	@Test
	void defaultKeysOnlyForDevelopmentTest() throws Exception {

		var documents = new YamlPropertySourceLoader().load("application",
				new FileSystemResource(Path.of("src/main/resources/application.yml")));
		for (var document : documents) {
			var isDev = "dev".equals(String.valueOf(document.getProperty("spring.config.activate.on-profile")));
			assertEquals(isDev, document.getProperty("jwt.secret") != null);
			assertEquals(isDev, document.getProperty("jwt.refresh") != null);
		}
	}
}
