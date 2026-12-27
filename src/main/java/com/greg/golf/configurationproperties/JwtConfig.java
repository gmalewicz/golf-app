package com.greg.golf.configurationproperties;

import jakarta.validation.constraints.AssertTrue;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import lombok.Data;

@Data
@Validated
@ConfigurationProperties("jwt")
public class JwtConfig {

	// HS512 needs keys of at least 64 bytes
	private static final int MIN_KEY_LENGTH = 64;

	private String secret;
	private String refresh;

	// A single check instead of constraints on the fields, because a failed field constraint prints the key to the log
	@AssertTrue(message = "jwt.secret and jwt.refresh must be set and have at least 64 characters")
	public boolean isKeysValid() {
		return isLongEnough(secret) && isLongEnough(refresh);
	}

	private static boolean isLongEnough(String key) {
		return key != null && key.length() >= MIN_KEY_LENGTH;
	}
}
