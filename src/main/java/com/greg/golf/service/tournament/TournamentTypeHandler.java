package com.greg.golf.service.tournament;

import java.util.List;
import java.util.Set;

import com.greg.golf.entity.Round;
import com.greg.golf.entity.Tournament;
import com.greg.golf.entity.TournamentResult;
import com.greg.golf.entity.TournamentRound;
import com.greg.golf.error.TournamentTypeNotSupportedException;

/**
 * Type specific rules of a tournament: eligibility of a round, result calculation, sorting and player restrictions.
 * Adding a new tournament format requires a new {@link TournamentType} value and a new implementation registered
 * as a Spring component.
 */
public interface TournamentTypeHandler {

	TournamentType type();

	/** Defaults and required fields of a new tournament. */
	void validateNew(Tournament tournament);

	/** Results sorted for display. */
	List<TournamentResult> getResults(Tournament tournament);

	/** Rounds that can be added to the tournament. */
	List<Round> getApplicableRounds(Tournament tournament);

	/** Adds the round; subjectId is the id of a player (a member of the team) the round is added for, may be null. */
	List<TournamentRound> addRound(Tournament tournament, Round round, Long subjectId);

	void removeRound(TournamentResult result, Integer roundId);

	void deleteResult(TournamentResult result);

	/** Throws when players cannot be added to or removed from the tournament. */
	void beforePlayersChange(Tournament tournament);

	/** Called after the player has been accepted for removal from the tournament. */
	void onPlayerRemoved(Tournament tournament, Long playerId);

	/** Called after all players have been accepted for removal from the tournament. */
	void onPlayersCleared(Tournament tournament);

	/** Throws when the tournament cannot be closed. */
	void beforeClose(Tournament tournament);

	List<TournamentResult> sortForNotification(Tournament tournament, Integer sort);

	String notificationTemplate();

	Set<Integer> supportedNotificationSorts();

	/** True when the tournament is played by teams defined in the tournament. */
	default boolean supportsTeams() {
		return false;
	}

	/** Allowed numbers of players in a team for the team size mode of the tournament. */
	default Set<Integer> allowedTeamSizes(Tournament tournament) {
		throw new TournamentTypeNotSupportedException();
	}

	/** Creates a new team round on behalf of the team and adds it to the tournament. */
	default TournamentRound addTeamRoundOnBehalf(Tournament tournament, Long teamId, TeamRoundInput input) {
		throw new TournamentTypeNotSupportedException();
	}

	/** Replaces the score cards and tees of a team round and recalculates the team result. */
	default TournamentRound updateTeamRoundOnBehalf(Tournament tournament, Long teamId, Long roundId,
			TeamRoundInput input) {
		throw new TournamentTypeNotSupportedException();
	}
}
