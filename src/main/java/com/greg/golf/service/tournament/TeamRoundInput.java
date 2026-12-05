package com.greg.golf.service.tournament;

import java.util.List;
import java.util.Map;

/**
 * Team round entered on behalf of a team.
 *
 * @param courseId   course of the round
 * @param strokes    team gross strokes per hole (18 values, 16 means the ball has been picked up)
 * @param pats       team putts per hole, may be null
 * @param penalties  team penalties per hole, may be null
 * @param playerTees tee id for each team player (player id to tee id)
 */
public record TeamRoundInput(Long courseId, List<Integer> strokes, List<Integer> pats, List<Integer> penalties,
		Map<Long, Long> playerTees) {
}
