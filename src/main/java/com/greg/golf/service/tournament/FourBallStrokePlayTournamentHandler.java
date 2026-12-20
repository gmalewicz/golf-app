package com.greg.golf.service.tournament;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import org.springframework.stereotype.Component;

import com.greg.golf.entity.*;
import com.greg.golf.entity.helpers.Common;
import com.greg.golf.error.*;
import com.greg.golf.repository.*;
import com.greg.golf.service.CourseService;
import com.greg.golf.service.RoundService;

/**
 * Four Ball Stroke Play tournament (CR-09): one result per team of 2 or 3 players (the team size mode of the
 * tournament) defined in the tournament. The net
 * result of a team in a round is the sum of the better net scores of the team players on the holes (CR-06), the
 * playing handicap of a player is the unrounded course handicap multiplied by the allowance of the tournament.
 */
@Component
public class FourBallStrokePlayTournamentHandler extends TeamTournamentHandler {

	static final List<Float> ALLOWANCES = List.of(1f, 0.9f, 0.85f);
	private static final double ALLOWANCE_TOLERANCE = 0.0001;

	private final CourseTeeRepository courseTeeRepository;

	@SuppressWarnings("java:S107") // the dependencies of the shared team plumbing
	public FourBallStrokePlayTournamentHandler(TournamentRepository tournamentRepository,
			TournamentResultRepository tournamentResultRepository, TournamentRoundRepository tournamentRoundRepository,
			TournamentTeamRepository tournamentTeamRepository,
			TournamentTeamPlayerRepository tournamentTeamPlayerRepository,
			TournamentPlayerRepository tournamentPlayerRepository, PlayerRoundRepository playerRoundRepository,
			PlayerRepository playerRepository, RoundRepository roundRepository, RoundService roundService,
			CourseService courseService, CourseTeeRepository courseTeeRepository) {

		super(tournamentRepository, tournamentResultRepository, tournamentRoundRepository, tournamentTeamRepository,
				tournamentTeamPlayerRepository, tournamentPlayerRepository, playerRoundRepository, playerRepository,
				roundRepository, roundService, courseService, courseTeeRepository);
		this.courseTeeRepository = courseTeeRepository;
	}

	/** Best ball result of a team: gross strokes of the counting players, net strokes and the stroke play flag. */
	record BestBallScore(int gross, int net, boolean strokes) {
	}

	@Override
	public TournamentType type() {
		return TournamentType.FOUR_BALL_STROKE_PLAY;
	}

	@Override
	protected int roundFormat() {
		return Common.FOUR_BALL_STROKE_PLAY_FORMAT;
	}

	@Override
	protected String formatName() {
		return "Four Ball Stroke Play";
	}

	@Override
	protected void applyNewTournamentDefaults(Tournament tournament) {

		var allowance = tournament.getPlayHcpMultiplayer();
		if (allowance == null || ALLOWANCES.stream().noneMatch(allowed -> Math.abs(allowed - allowance) < ALLOWANCE_TOLERANCE)) {
			throw new IllegalArgumentException("The handicap allowance must be 100%, 90% or 85%");
		}
		// a tournament created without the team size has teams of 2 players
		var teamSizeMode = tournament.getTeamSizeMode() == null ? TeamSizeMode.TWO : TeamSizeMode.fromCode(tournament.getTeamSizeMode());
		tournament.setTeamSizeMode(teamSizeMode.getCode());
		tournament.setMaxPlayHcp(DEFAULT_MAX_PLAY_HCP);
	}

	@Override
	public Set<Integer> allowedTeamSizes(Tournament tournament) {
		return TeamSizeMode.fromCode(tournament.getTeamSizeMode()).getAllowedSizes();
	}

	@Override
	protected Float roundMpFormat(Tournament tournament) {
		return tournament.getPlayHcpMultiplayer();
	}

	@Override
	protected void verifyInput(TeamRoundInput input, List<Long> members) {

		var playerHoles = input.playerHoles();
		if (playerHoles == null || !playerHoles.keySet().containsAll(members)) {
			throw new RoundNotApplicableForTournamentException("strokes must be entered for each team player");
		}
		members.forEach(playerId -> {
			var holes = playerHoles.get(playerId);
			verifyHoles(holes.strokes(), 1, Common.HOLE_GIVEN_UP, "strokes", true);
			verifyHoles(holes.pats(), 0, 10, "putts", false);
			verifyHoles(holes.penalties(), 0, 5, "penalties", false);
		});
	}

	@Override
	protected List<ScoreCard> buildScoreCards(Round round, Player player, TeamRoundInput input,
			Map<Integer, ScoreCard> previous) {

		var holes = input.playerHoles().get(player.getId());
		return newScoreCards(round, player, holes.strokes(), holes.pats(), holes.penalties(), previous);
	}

	@Override
	protected void verifyRoundScores(Round round, List<Long> members) {
		// the two players may have different strokes
		verifyHolesEntered(round, members);
	}

	@Override
	protected TeamRoundScore score(Tournament tournament, Round round, List<PlayerRound> playerRounds,
			Map<Long, Float> whs) {

		var allowance = toDecimal(tournament.getPlayHcpMultiplayer());
		var holes = round.getCourse().getHoles();
		int par = round.getCourse().getPar();

		var details = new ArrayList<TournamentRoundPlayer>();
		var strokes = new int[playerRounds.size()][TOURNAMENT_HOLES];
		var holeHcp = new int[playerRounds.size()][];

		for (int i = 0; i < playerRounds.size(); i++) {
			var playerRound = playerRounds.get(i);
			var playerId = playerRound.getPlayerId();
			var playerWhs = whs.get(playerId);
			if (playerWhs == null) {
				throw new RoundNotApplicableForTournamentException("the player is not a player of the tournament");
			}

			var unrounded = unroundedCourseHcp(playerWhs, playerRound.getSr(), playerRound.getCr(), par);
			int playingHcp = playingHcp(unrounded, allowance);
			holeHcp[i] = holeHandicaps(playingHcp, holes.stream().map(Hole::getSi).toList());

			for (var scoreCard : round.getScoreCard()) {
				if (scoreCard.getPlayer().getId().equals(playerId)) {
					strokes[i][scoreCard.getHole() - 1] = scoreCard.getStroke();
				}
			}

			var detail = new TournamentRoundPlayer();
			detail.setPlayerId(playerId);
			detail.setPosition(i + 1);
			detail.setTee(teeName(playerRound));
			detail.setWhs(playerWhs);
			detail.setCourseHcp(round(unrounded));
			detail.setPlayingHcp(playingHcp);
			details.add(detail);
		}

		var best = bestBallScore(strokes, holeHcp);
		// the fields of a single player do not apply to a team round, the UI shows the per player details
		return new TeamRoundScore(best.gross(), best.net(), best.strokes(), 0, 0, 0f, details);
	}

	@Override
	protected String roundTee(List<PlayerRound> playerRounds) {
		// the players play from different tees, the tee of each player is in the player details
		return null;
	}

	private String teeName(PlayerRound playerRound) {
		return playerRound.getTeeId() == null ? null
				: courseTeeRepository.findById(playerRound.getTeeId()).map(CourseTee::getTee).orElse(null);
	}

	/** Floats are converted through their decimal form so that 0.9f is 0.9 as on the frontend. */
	static BigDecimal toDecimal(Float value) {
		return new BigDecimal(Float.toString(value));
	}

	/** Exact value, divided by 113 last with a scale that is far beyond the precision needed for rounding. */
	static BigDecimal unroundedCourseHcp(Float whs, Integer sr, Float cr, int par) {
		return toDecimal(whs).multiply(BigDecimal.valueOf(sr))
				.divide(BigDecimal.valueOf(113), 20, RoundingMode.HALF_EVEN)
				.add(toDecimal(cr)).subtract(BigDecimal.valueOf(par));
	}

	/** The allowance is applied to the unrounded course handicap and the result is rounded once. */
	static int playingHcp(BigDecimal unroundedCourseHcp, BigDecimal allowance) {
		return round(unroundedCourseHcp.multiply(allowance));
	}

	/** Same tie rule as Math.round: half values go towards positive infinity (-9.5 gives -9, 9.5 gives 10). */
	static int round(BigDecimal value) {
		return value.add(new BigDecimal("0.5")).setScale(0, RoundingMode.FLOOR).intValueExact();
	}

	/**
	 * Handicap strokes received on each hole: playingHcp / 18 on every hole and one more on the holes with the stroke
	 * index up to the remainder (as in stroke play and calculateHoleHCP on the frontend, also for a negative handicap).
	 *
	 * @param strokeIndexes stroke index of the holes 1..18
	 */
	static int[] holeHandicaps(int playingHcp, List<Integer> strokeIndexes) {

		int hcpAll = Math.floorDiv(playingHcp, TOURNAMENT_HOLES);
		int hcpIncMaxHole = playingHcp - hcpAll * TOURNAMENT_HOLES;
		return strokeIndexes.stream()
				.mapToInt(si -> hcpIncMaxHole > 0 && si <= hcpIncMaxHole ? hcpAll + 1 : hcpAll)
				.toArray();
	}

	/**
	 * Best ball result of a team: the lowest net score (stroke minus the handicap strokes of the hole) of the players
	 * that did not pick up the ball, counted only when all players entered a score for the hole; on a tie the lower gross
	 * counts. A hole on which all players picked up the ball is excluded; the round is a stroke round when at least one
	 * hole is counted.
	 *
	 * @param strokes gross strokes [player][hole], 0 when not entered, 16 when the ball has been picked up
	 * @param holeHcp handicap strokes received [player][hole]
	 */
	static BestBallScore bestBallScore(int[][] strokes, int[][] holeHcp) {

		int gross = 0;
		int net = 0;
		int countedHoles = 0;

		for (int hole = 0; hole < TOURNAMENT_HOLES; hole++) {
			final int holeIdx = hole;
			boolean allEntered = IntStream.range(0, strokes.length).allMatch(player -> strokes[player][holeIdx] > 0);
			if (!allEntered) {
				continue;
			}

			var counting = IntStream.range(0, strokes.length)
					.filter(player -> strokes[player][holeIdx] < Common.HOLE_GIVEN_UP)
					.boxed()
					.toList();
			if (!counting.isEmpty()) {
				int bestPlayer = bestPlayer(counting, strokes, holeHcp, hole);
				gross += strokes[bestPlayer][hole];
				net += strokes[bestPlayer][hole] - holeHcp[bestPlayer][hole];
				countedHoles++;
			}
		}

		return new BestBallScore(gross, net, countedHoles > 0);
	}

	private static int bestPlayer(List<Integer> counting, int[][] strokes, int[][] holeHcp, int hole) {

		int bestPlayer = counting.getFirst();
		for (int player : counting) {
			int playerNet = strokes[player][hole] - holeHcp[player][hole];
			int bestNet = strokes[bestPlayer][hole] - holeHcp[bestPlayer][hole];
			if (playerNet < bestNet || (playerNet == bestNet && strokes[player][hole] < strokes[bestPlayer][hole])) {
				bestPlayer = player;
			}
		}
		return bestPlayer;
	}
}
