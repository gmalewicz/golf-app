package com.greg.golf.service.tournament;

import java.util.Arrays;

/**
 * Supported tournament types. A new format requires a new value here and a new {@link TournamentTypeHandler}.
 */
public enum TournamentType {

	STROKE_PLAY(0),
	TEXAS_SCRAMBLE(1),
	FOUR_BALL_STROKE_PLAY(2);

	private final int code;

	TournamentType(int code) {
		this.code = code;
	}

	public int getCode() {
		return code;
	}

	public static TournamentType fromCode(Integer code) {
		if (code == null) {
			return STROKE_PLAY;
		}
		return Arrays.stream(values())
				.filter(type -> type.code == code)
				.findFirst()
				.orElseThrow(com.greg.golf.error.TournamentTypeNotSupportedException::new);
	}
}