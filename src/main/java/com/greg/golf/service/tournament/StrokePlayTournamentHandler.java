package com.greg.golf.service.tournament;

import java.util.List;
import java.util.Set;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import com.greg.golf.entity.Round;
import com.greg.golf.entity.Tournament;
import com.greg.golf.entity.TournamentResult;
import com.greg.golf.entity.TournamentRound;
import com.greg.golf.service.TournamentService;

/**
 * Stroke play tournament (the original tournament type). The rules are implemented by the strokePlay* methods of
 * {@link TournamentService}, unchanged by the introduction of the tournament types.
 */
@Component
public class StrokePlayTournamentHandler implements TournamentTypeHandler {

	private final TournamentService tournamentService;

	public StrokePlayTournamentHandler(@Lazy TournamentService tournamentService) {
		this.tournamentService = tournamentService;
	}

	@Override
	public TournamentType type() {
		return TournamentType.STROKE_PLAY;
	}

	@Override
	public void validateNew(Tournament tournament) {
		tournament.setTeamSizeMode(null);
	}

	@Override
	public List<TournamentResult> getResults(Tournament tournament) {
		return tournamentService.strokePlayFindResults(tournament);
	}

	@Override
	public List<Round> getApplicableRounds(Tournament tournament) {
		return tournamentService.strokePlayGetApplicableRounds(tournament);
	}

	@Override
	public List<TournamentRound> addRound(Tournament tournament, Round round, Long subjectId) {
		return tournamentService.updateTournamentResult(round, tournament, subjectId);
	}

	@Override
	public void removeRound(TournamentResult result, Integer roundId) {
		tournamentService.strokePlayDeleteTournamentRound(result, roundId);
	}

	@Override
	public void deleteResult(TournamentResult result) {
		tournamentService.strokePlayDeleteResult(result);
	}

	@Override
	public void beforePlayersChange(Tournament tournament) {
		// no restrictions
	}

	@Override
	public void onPlayerRemoved(Tournament tournament, Long playerId) {
		// nothing to do
	}

	@Override
	public void onPlayersCleared(Tournament tournament) {
		// nothing to do
	}

	@Override
	public void beforeClose(Tournament tournament) {
		// no restrictions
	}

	@Override
	public List<TournamentResult> sortForNotification(Tournament tournament, Integer sort) {
		return tournamentService.sortResults(tournament, sort);
	}

	@Override
	public String notificationTemplate() {
		return "TournamentResultsTemplate.html";
	}

	@Override
	public Set<Integer> supportedNotificationSorts() {
		return Set.of(TournamentService.SORT_STB_NET, TournamentService.SORT_STB, TournamentService.SORT_STR_NET,
				TournamentService.SORT_STR);
	}
}
