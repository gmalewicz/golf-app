package com.greg.golf.ratelimit;

import com.greg.golf.configurationproperties.Oauth2Config;
import com.greg.golf.configurationproperties.RateLimitProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableConfigurationProperties({ RateLimitProperties.class, Oauth2Config.class })
public class RateLimitConfiguration {

	@Bean
	public RateLimitService rateLimitService(RateLimitProperties properties, ObjectProvider<MeterRegistry> registry) {
		return new RateLimitService(properties, registry.getIfAvailable(() -> Metrics.globalRegistry));
	}

	@Bean
	public ClientKeyResolver clientKeyResolver(ObjectProvider<MeterRegistry> registry) {
		return new ClientKeyResolver(registry.getIfAvailable(() -> Metrics.globalRegistry));
	}

	@Bean
	public LoginRateLimiter loginRateLimiter(RateLimitService rateLimitService, ClientKeyResolver clientKeyResolver) {
		return new LoginRateLimiter(rateLimitService, clientKeyResolver);
	}

	@Bean
	public RateLimitResponseWriter rateLimitResponseWriter(MessageSource messageSource, JsonMapper jsonMapper) {
		return new RateLimitResponseWriter(messageSource, jsonMapper);
	}
}
