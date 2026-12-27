package com.greg.golf.configurationproperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties("rate-limit")
public class RateLimitProperties {

	public enum Mode {
		OFF,
		// limits are evaluated and logged, nothing is blocked
		SHADOW,
		ENFORCE
	}

	// used by every policy without its own mode
	private Mode mode = Mode.SHADOW;

	// key: policy id, see RateLimitPolicy
	private Map<String, Policy> policies = new LinkedHashMap<>();

	@Getter
	@Setter
	public static class Policy {

		private Mode mode;

		private List<Limit> limits = new ArrayList<>();
	}

	@Getter
	@Setter
	public static class Limit {

		// maximum number of tokens, i.e. the allowed burst
		private long capacity;

		// tokens added per period, equal to capacity when not set
		private Long refill;

		private Duration period;

		public long refillOrCapacity() {
			return refill == null ? capacity : refill;
		}
	}
}
