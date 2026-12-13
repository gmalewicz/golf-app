package com.greg.golf.service.tournament;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.greg.golf.entity.Tournament;
import com.greg.golf.entity.TournamentPlayer;
import com.greg.golf.entity.TournamentTeam;
import com.greg.golf.entity.TournamentTeamPlayer;
import com.greg.golf.error.InvalidTeamsException;
import com.greg.golf.error.TeamsFinalizedException;
import com.greg.golf.error.TournamentTypeNotSupportedException;
import com.greg.golf.repository.TournamentPlayerRepository;
import com.greg.golf.repository.TournamentRepository;
import com.greg.golf.repository.TournamentTeamRepository;
import com.greg.golf.service.helpers.RoleVerification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Team definition of team tournaments (Texas Scramble, CR-08). Teams are edited on the client and saved as a whole;
 * only the finalization enforces that all tournament players are assigned to valid teams. Finalization is
 * irreversible, draft teams are visible to the tournament owner only.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TournamentTeamService {

	private final TournamentRepository tournamentRepository;
	private final TournamentTeamRepository tournamentTeamRepository;
	private final TournamentPlayerRepository tournamentPlayerRepository;
	private final TournamentTypeRegistry tournamentTypeRegistry;

	public record TournamentTeams(boolean finalized, Integer teamSizeMode, List<TournamentTeam> teams) {
	}

	@Transactional(readOnly = true)
	public TournamentTeams getTeams(Long tournamentId) {

		var tournament = getTeamTournament(tournamentId);
		boolean finalized = Boolean.TRUE.equals(tournament.getTeamsFinalized());

		List<TournamentTeam> teams = new ArrayList<>();
		if (finalized || isOwner(tournament)) {
			teams = tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(tournamentId);
		}
		return new TournamentTeams(finalized, tournament.getTeamSizeMode(), teams);
	}

	@Transactional
	public void saveTeams(Long tournamentId, List<TournamentTeam> teams) {

		var tournament = getDraftTournament(tournamentId, "Attempt to save teams by unauthorized user");
		var players = tournamentPlayerRepository.findByTournamentId(tournamentId)
				.stream()
				.collect(Collectors.toMap(TournamentPlayer::getPlayerId, tp -> tp));
		var maxSize = tournamentTypeRegistry.get(tournament).allowedTeamSizes(tournament)
				.stream().mapToInt(Integer::intValue).max().orElseThrow();

		validateDraft(teams, players.keySet(), maxSize);

		// replace the teams; flush the removal first because of the unique constraints
		tournament.getTeams().clear();
		tournamentRepository.saveAndFlush(tournament);

		teams.forEach(team -> {
			var newTeam = new TournamentTeam();
			newTeam.setTournament(tournament);
			newTeam.setTeamNumber(team.getTeamNumber());
			for (int i = 0; i < team.getPlayers().size(); i++) {
				var playerId = team.getPlayers().get(i).getPlayerId();
				var teamPlayer = new TournamentTeamPlayer();
				teamPlayer.setTeam(newTeam);
				teamPlayer.setTournamentId(tournamentId);
				teamPlayer.setPlayerId(playerId);
				teamPlayer.setNick(players.get(playerId).getNick());
				teamPlayer.setPlayerOrder(i);
				newTeam.getPlayers().add(teamPlayer);
			}
			tournament.getTeams().add(newTeam);
		});
		tournamentRepository.save(tournament);
	}

	@Transactional
	public void finalizeTeams(Long tournamentId) {

		var tournament = getDraftTournament(tournamentId, "Attempt to finalize teams by unauthorized user");
		var playerIds = tournamentPlayerRepository.findByTournamentId(tournamentId)
				.stream()
				.map(TournamentPlayer::getPlayerId)
				.collect(Collectors.toSet());
		var teams = tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(tournamentId);

		validateFinal(teams, playerIds, tournamentTypeRegistry.get(tournament).allowedTeamSizes(tournament));

		tournament.setTeamsFinalized(true);
		tournamentRepository.save(tournament);
	}

	@Transactional
	public void deleteTeams(Long tournamentId) {

		var tournament = getDraftTournament(tournamentId, "Attempt to delete teams by unauthorized user");
		tournament.getTeams().clear();
		tournamentRepository.save(tournament);
	}

	/**
	 * Draft rules: known players only, a player in one team only, unique positive team numbers, no empty team and
	 * no team above the maximal size. Unassigned players and too small teams are allowed.
	 */
	static void validateDraft(List<TournamentTeam> teams, Set<Long> tournamentPlayers, int maxSize) {

		var teamNumbers = new HashSet<Integer>();
		var assigned = new HashSet<Long>();
		teams.forEach(team -> {
			if (team.getTeamNumber() == null || team.getTeamNumber() < 1 || !teamNumbers.add(team.getTeamNumber())) {
				throw new InvalidTeamsException("team numbers must be unique positive numbers");
			}
			if (team.getPlayers() == null || team.getPlayers().isEmpty()) {
				throw new InvalidTeamsException("a team must have at least one player");
			}
			if (team.getPlayers().size() > maxSize) {
				throw new InvalidTeamsException("a team can have at most " + maxSize + " players");
			}
			team.getPlayers().forEach(player -> {
				if (!tournamentPlayers.contains(player.getPlayerId())) {
					throw new InvalidTeamsException("the player does not participate in the tournament");
				}
				if (!assigned.add(player.getPlayerId())) {
					throw new InvalidTeamsException("a player can belong to one team only");
				}
			});
		});
	}

	/** Final rules: at least one team, every team has an allowed size and all tournament players are assigned. */
	static void validateFinal(List<TournamentTeam> teams, Set<Long> tournamentPlayers,
			Set<Integer> allowedSizes) {

		if (teams.isEmpty()) {
			throw new InvalidTeamsException("no team has been defined");
		}
		if (teams.stream().anyMatch(team -> !allowedSizes.contains(team.getPlayers().size()))) {
			throw new InvalidTeamsException("a team has an invalid number of players");
		}
		var assigned = teams.stream()
				.flatMap(team -> team.getPlayers().stream())
				.map(TournamentTeamPlayer::getPlayerId)
				.collect(Collectors.toSet());
		if (!assigned.equals(tournamentPlayers)) {
			throw new InvalidTeamsException("all tournament players must be assigned to a team");
		}
	}

	private Tournament getTeamTournament(Long tournamentId) {

		return verifyTeamSupport(tournamentRepository.findById(tournamentId).orElseThrow());
	}

	// the tournament is locked, so the finalization check below is not outdated when the changes are applied
	private Tournament getDraftTournament(Long tournamentId, String errorTxt) {

		var tournament = verifyTeamSupport(tournamentRepository.findByIdForUpdate(tournamentId).orElseThrow());
		RoleVerification.verifyPlayer(tournament.getPlayer().getId(), errorTxt);
		if (Boolean.TRUE.equals(tournament.getTeamsFinalized())) {
			throw new TeamsFinalizedException();
		}
		return tournament;
	}

	private Tournament verifyTeamSupport(Tournament tournament) {

		if (!tournamentTypeRegistry.get(tournament).supportsTeams()) {
			throw new TournamentTypeNotSupportedException();
		}
		return tournament;
	}

	private static boolean isOwner(Tournament tournament) {

		var authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication != null
				&& Objects.equals(authentication.getName(), String.valueOf(tournament.getPlayer().getId()));
	}
}
