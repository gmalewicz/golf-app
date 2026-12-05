package com.greg.golf.service.tournament;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Team handicap of the Texas Scramble format (CR-07). The percentages are applied from the lowest to the highest
 * handicap of the team: 2 players - 35%, 15%; 3 players - 30%, 20%, 10%.
 */
public final class TexasScrambleAllowances {

	private static final int[] TWO_PLAYERS = {35, 15};
	private static final int[] THREE_PLAYERS = {30, 20, 10};

	private TexasScrambleAllowances() {
		throw new IllegalStateException("Utility class");
	}

	public static int[] weights(int teamSize) {
		return switch (teamSize) {
			case 2 -> TWO_PLAYERS;
			case 3 -> THREE_PLAYERS;
			default -> throw new IllegalArgumentException("Unsupported team size " + teamSize);
		};
	}

	/**
	 * Percentage applied to each player.
	 * @param hcps handicaps in the team order, players with equal handicaps are ordered by that order
	 * @return percentages in the same order as hcps
	 */
	public static int[] allowances(List<Double> hcps) {

		var weights = weights(hcps.size());
		var ordered = IntStream.range(0, hcps.size()).boxed()
				.sorted((i1, i2) -> {
					int cmp = Double.compare(hcps.get(i1), hcps.get(i2));
					return cmp != 0 ? cmp : Integer.compare(i1, i2);
				})
				.toList();
		var result = new int[hcps.size()];
		for (int rank = 0; rank < ordered.size(); rank++) {
			result[ordered.get(rank)] = weights[rank];
		}
		return result;
	}

	/** Not rounded sum of the allowances applied to the values. */
	public static double apply(List<Double> values, List<Double> orderingHcps) {

		var allowances = allowances(orderingHcps);
		double sum = 0;
		for (int i = 0; i < values.size(); i++) {
			sum += values.get(i) * allowances[i] / 100.0;
		}
		return sum;
	}

	/** Rounded team handicap. */
	public static int teamHandicap(List<Double> unroundedCourseHcps) {
		return (int) Math.round(apply(unroundedCourseHcps, unroundedCourseHcps));
	}
}