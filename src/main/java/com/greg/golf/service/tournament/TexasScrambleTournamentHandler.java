package com.greg.golf.service.tournament;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.greg.golf.entity.*;
import com.greg.golf.entity.helpers.Common;
import com.greg.golf.error.*;
import com.greg.golf.repository.*;
import com.greg.golf.service.CourseService;
import com.greg.golf.service.RoundService;
import com.greg.golf.service.TournamentService;

/**
 * Texas Scramble tournament: one result per team defined in the tournament (CR-08). A team plays one ball, so the
 * team gross strokes are the strokes of any team player, the team handicap is calculated as in CR-07.
 * Called from the transactional methods of {@link TournamentService}.
 */
@Component
public class TexasScrambleTournamentHandler extends TeamTournamentHandler {

	@SuppressWarnings("java:S107") // the dependencies of the shared team plumbing
	public TexasScrambleTournamentHandler(TournamentRepository tournamentRepository,
			TournamentResultRepository tournamentResultRepository, TournamentRoundRepository tournamentRoundRepository,
			TournamentTeamRepository tournamentTeamRepository,
			TournamentTeamPlayerRepository tournamentTeamPlayerRepository,
			TournamentPlayerRepository tournamentPlayerRepository, PlayerRoundRepository playerRoundRepository,
			PlayerRepository playerRepository, RoundRepository roundRepository, RoundService roundService,
			CourseService courseService, CourseTeeRepository courseTeeRepository) {

		super(tournamentRepository, tournamentResultRepository, tournamentRoundRepository, tournamentTeamRepository,
				tournamentTeamPlayerRepository, tournamentPlayerRepository, playerRoundRepository, playerRepository,
				roundRepository, roundService, courseService, courseTeeRepository);
	}

	@Override
	public TournamentType type() {
		return TournamentType.TEXAS_SCRAMBLE;
	}

	@Override
	protected int roundFormat() {
		return Common.TEXAS_SCRAMBLE_FORMAT;
	}

	@Override
	protected String formatName() {
		return "Texas Scramble";
	}

	@Override
	protected void applyNewTournamentDefaults(Tournament tournament) {
		TeamSizeMode.fromCode(tournament.getTeamSizeMode());
		tournament.setPlayHcpMultiplayer((float) TournamentService.DEFAULT_PLAYING_MULTIPLIER);
		tournament.setMaxPlayHcp(DEFAULT_MAX_PLAY_HCP);
	}

	@Override
	public Set<Integer> allowedTeamSizes(Tournament tournament) {
		return TeamSizeMode.fromCode(tournament.getTeamSizeMode()).getAllowedSizes();
	}

	@Override
	protected void verifyInput(TeamRoundInput input, List<Long> members) {

		verifyHoles(input.strokes(), 1, Common.HOLE_GIVEN_UP, "strokes", true);
		verifyHoles(input.pats(), 0, 10, "putts", false);
		verifyHoles(input.penalties(), 0, 5, "penalties", false);
	}

	@Override
	protected List<ScoreCard> buildScoreCards(Round round, Player player, TeamRoundInput input,
			Map<Integer, ScoreCard> previous) {

		return newScoreCards(round, player, input.strokes(), input.pats(), input.penalties(), previous);
	}

	@Override
	protected void verifyRoundScores(Round round, List<Long> members) {

		// the duplicated cards are rejected before the number of the holes is checked
		var strokes = members.stream().map(playerId -> strokesPerHole(round, playerId)).toList();
		verifyHolesEntered(round, members);

		// the team plays one ball, so the strokes of all team players must be the same
		if (strokes.stream().distinct().count() > 1) {
			throw new RoundNotApplicableForTournamentException("the team players have different strokes in the round");
		}
	}

	private static Map<Integer, Integer> strokesPerHole(Round round, Long playerId) {

		var cards = round.getScoreCard()
				.stream()
				.filter(scoreCard -> scoreCard.getPlayer().getId().equals(playerId))
				.toList();
		if (cards.stream().map(ScoreCard::getHole).distinct().count() != cards.size()) {
			throw new RoundNotApplicableForTournamentException("a team player has more than one score card for a hole");
		}
		return cards.stream().collect(Collectors.toMap(ScoreCard::getHole, ScoreCard::getStroke));
	}

	@Override
	protected TeamRoundScore score(Tournament tournament, Round round, List<PlayerRound> playerRounds,
			Map<Long, Float> whs) {

		var handicap = teamHandicap(playerRounds.stream().map(pr -> whs.get(pr.getPlayerId())).toList(),
				playerRounds.stream().map(PlayerRound::getSr).toList(),
				playerRounds.stream().map(PlayerRound::getCr).toList(),
				round.getCourse().getPar());

		var firstPlayerId = playerRounds.getFirst().getPlayerId();
		var teamCards = round.getScoreCard()
				.stream()
				.filter(scoreCard -> scoreCard.getPlayer().getId().equals(firstPlayerId))
				.toList();
		boolean strokeApplicable = teamCards.stream().noneMatch(scoreCard -> scoreCard.getStroke() >= Common.HOLE_GIVEN_UP);
		int grossStrokes = 0;
		int netStrokes = 0;
		if (strokeApplicable) {
			grossStrokes = teamCards.stream().mapToInt(ScoreCard::getStroke).sum();
			netStrokes = Math.max(0, grossStrokes - handicap.playingHcp());
		}

		return new TeamRoundScore(grossStrokes, netStrokes, strokeApplicable, handicap.playingHcp(),
				handicap.playingHcp(), handicap.index(), new ArrayList<>());
	}

	record TeamHandicap(int playingHcp, float index) {
	}

	/**
	 * Team handicap (CR-07): the allowances are applied to the unrounded course handicaps ordered from the lowest
	 * to the highest; the team index applies the same allowances to the WHS.
	 */
	static TeamHandicap teamHandicap(List<Float> whs, List<Integer> sr, List<Float> cr, int par) {

		var courseHcps = new ArrayList<Double>();
		var indexes = new ArrayList<Double>();
		for (int i = 0; i < whs.size(); i++) {
			courseHcps.add(whs.get(i) * sr.get(i) / 113.0 + cr.get(i) - par);
			indexes.add(whs.get(i).doubleValue());
		}

		var playingHcp = (int) Math.round(TexasScrambleAllowances.apply(courseHcps, courseHcps));
		var index = (float) (Math.round(TexasScrambleAllowances.apply(indexes, courseHcps) * 10) / 10.0);
		return new TeamHandicap(playingHcp, index);
	}
}
