package com.greg.golf.service.tournament;

import java.util.Arrays;
import java.util.Set;

import com.greg.golf.error.InvalidTeamsException;

/**
 * Team size mode of a team tournament (Texas Scramble).
 */
public enum TeamSizeMode {

	TWO(1, Set.of(2)),
	THREE(2, Set.of(3)),
	MIXED(3, Set.of(2, 3));

	private final int code;
	private final Set<Integer> allowedSizes;

	TeamSizeMode(int code, Set<Integer> allowedSizes) {
		this.code = code;
		this.allowedSizes = allowedSizes;
	}

	public int getCode() {
		return code;
	}

	public Set<Integer> getAllowedSizes() {
		return allowedSizes;
	}

	public int maxSize() {
		return allowedSizes.stream().mapToInt(Integer::intValue).max().orElseThrow();
	}

	public static TeamSizeMode fromCode(Integer code) {
		return Arrays.stream(values())
				.filter(mode -> code != null && mode.code == code)
				.findFirst()
				.orElseThrow(() -> new InvalidTeamsException("team size mode is not defined"));
	}
}
