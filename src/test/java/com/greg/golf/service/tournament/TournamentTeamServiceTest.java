package com.greg.golf.service.tournament;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.greg.golf.entity.Player;
import com.greg.golf.entity.Tournament;
import com.greg.golf.entity.TournamentPlayer;
import com.greg.golf.entity.TournamentTeam;
import com.greg.golf.entity.TournamentTeamPlayer;
import com.greg.golf.error.InvalidTeamsException;
import com.greg.golf.error.TeamsFinalizedException;
import com.greg.golf.error.TournamentTypeNotSupportedException;
import com.greg.golf.error.UnauthorizedException;
import com.greg.golf.repository.TournamentPlayerRepository;
import com.greg.golf.repository.TournamentRepository;
import com.greg.golf.repository.TournamentTeamRepository;

@ExtendWith(MockitoExtension.class)
class TournamentTeamServiceTest {

	private static final long OWNER = 1L;
	private static final long TOURNAMENT_ID = 10L;

	@Mock
	private TournamentRepository tournamentRepository;
	@Mock
	private TournamentTeamRepository tournamentTeamRepository;
	@Mock
	private TournamentPlayerRepository tournamentPlayerRepository;
	@Mock
	private TournamentTypeRegistry tournamentTypeRegistry;
	@Mock
	private TournamentTypeHandler handler;

	@InjectMocks
	private TournamentTeamService tournamentTeamService;

	private Tournament tournament;

	@BeforeEach
	void setUp() {

		var owner = new Player();
		owner.setId(OWNER);
		tournament = new Tournament();
		tournament.setId(TOURNAMENT_ID);
		tournament.setPlayer(owner);
		tournament.setType(TournamentType.TEXAS_SCRAMBLE.getCode());
		tournament.setTeamSizeMode(TeamSizeMode.TWO.getCode());

		lenient().when(tournamentRepository.findById(TOURNAMENT_ID)).thenReturn(Optional.of(tournament));
		lenient().when(tournamentRepository.findByIdForUpdate(TOURNAMENT_ID)).thenReturn(Optional.of(tournament));
		lenient().when(tournamentTypeRegistry.get(tournament)).thenReturn(handler);
		lenient().when(handler.supportsTeams()).thenReturn(true);
		lenient().when(handler.allowedTeamSizes(tournament)).thenReturn(Set.of(2));
		lenient().when(tournamentPlayerRepository.findByTournamentId(TOURNAMENT_ID))
				.thenReturn(List.of(tournamentPlayer(1L), tournamentPlayer(2L), tournamentPlayer(3L), tournamentPlayer(4L)));
		loginAs(OWNER);
	}

	@AfterEach
	void tearDown() {
		SecurityContextHolder.clearContext();
	}

	@DisplayName("Should hide draft teams from players other than the owner")
	@Test
	void draftTeamsVisibleToOwnerOnlyTest() {

		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 2L)));

		var ownerView = tournamentTeamService.getTeams(TOURNAMENT_ID);
		assertFalse(ownerView.finalized());
		assertThat(ownerView.teams()).hasSize(1);

		loginAs(5L);
		var playerView = tournamentTeamService.getTeams(TOURNAMENT_ID);
		assertFalse(playerView.finalized());
		assertThat(playerView.teams()).isEmpty();
		assertThat(playerView.teamSizeMode()).isEqualTo(TeamSizeMode.TWO.getCode());
	}

	@DisplayName("Should show finalized teams to all players")
	@Test
	void finalizedTeamsVisibleToAllTest() {

		tournament.setTeamsFinalized(true);
		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 2L)));
		loginAs(5L);

		var playerView = tournamentTeamService.getTeams(TOURNAMENT_ID);
		assertTrue(playerView.finalized());
		assertThat(playerView.teams()).hasSize(1);
	}

	@DisplayName("Should reject teams for a stroke play tournament")
	@Test
	void strokePlayNotSupportedTest() {

		when(handler.supportsTeams()).thenReturn(false);
		assertThrows(TournamentTypeNotSupportedException.class, () -> tournamentTeamService.getTeams(TOURNAMENT_ID));
	}

	@DisplayName("Should allow team modifications to the owner only")
	@Test
	void ownerOnlyTest() {

		loginAs(5L);
		List<TournamentTeam> teams = List.of(team(1, 1L, 2L));
		assertThrows(UnauthorizedException.class, () -> tournamentTeamService.saveTeams(TOURNAMENT_ID, teams));
		assertThrows(UnauthorizedException.class, () -> tournamentTeamService.finalizeTeams(TOURNAMENT_ID));
		assertThrows(UnauthorizedException.class, () -> tournamentTeamService.deleteTeams(TOURNAMENT_ID));
	}

	@DisplayName("Should reject every modification after finalization")
	@Test
	void noModificationAfterFinalizationTest() {

		tournament.setTeamsFinalized(true);
		List<TournamentTeam> teams = List.of(team(1, 1L, 2L));
		assertThrows(TeamsFinalizedException.class, () -> tournamentTeamService.saveTeams(TOURNAMENT_ID, teams));
		assertThrows(TeamsFinalizedException.class, () -> tournamentTeamService.finalizeTeams(TOURNAMENT_ID));
		assertThrows(TeamsFinalizedException.class, () -> tournamentTeamService.deleteTeams(TOURNAMENT_ID));
		verify(tournamentRepository, never()).save(any());
	}

	@DisplayName("Should save a draft replacing the teams, unassigned players are allowed")
	@Test
	void saveDraftTest() {

		var existing = team(1, 3L, 4L);
		existing.setTournament(tournament);
		tournament.getTeams().add(existing);

		tournamentTeamService.saveTeams(TOURNAMENT_ID, List.of(team(1, 2L, 1L), team(2, 3L)));

		verify(tournamentRepository).saveAndFlush(tournament);
		assertThat(tournament.getTeams()).hasSize(2);
		var first = tournament.getTeams().getFirst();
		assertThat(first.getTournament()).isSameAs(tournament);
		assertThat(first.getPlayers()).extracting(TournamentTeamPlayer::getPlayerId).containsExactly(2L, 1L);
		assertThat(first.getPlayers()).extracting(TournamentTeamPlayer::getPlayerOrder).containsExactly(0, 1);
		assertThat(first.getPlayers()).extracting(TournamentTeamPlayer::getNick).containsExactly("nick2", "nick1");
		assertThat(first.getPlayers()).extracting(TournamentTeamPlayer::getTournamentId).containsOnly(TOURNAMENT_ID);
	}

	@DisplayName("Should validate the draft teams")
	@Test
	void draftValidationTest() {

		var players = Set.of(1L, 2L, 3L, 4L);
		var valid = List.of(team(1, 1L), team(3, 2L, 3L));
		var foreignPlayer = List.of(team(1, 1L, 9L));
		var duplicatePlayer = List.of(team(1, 1L, 2L), team(2, 2L, 3L));
		var tooBig = List.of(team(1, 1L, 2L, 3L));
		var duplicateNumber = List.of(team(1, 1L), team(1, 2L));
		var empty = List.of(team(1));

		assertDoesNotThrow(() -> TournamentTeamService.validateDraft(valid, players, 2));
		assertThrows(InvalidTeamsException.class, () -> TournamentTeamService.validateDraft(foreignPlayer, players, 2));
		assertThrows(InvalidTeamsException.class, () -> TournamentTeamService.validateDraft(duplicatePlayer, players, 2));
		assertThrows(InvalidTeamsException.class, () -> TournamentTeamService.validateDraft(tooBig, players, 2));
		assertThrows(InvalidTeamsException.class, () -> TournamentTeamService.validateDraft(duplicateNumber, players, 2));
		assertThrows(InvalidTeamsException.class, () -> TournamentTeamService.validateDraft(empty, players, 2));
	}

	@DisplayName("Should finalize only complete and valid teams")
	@Test
	void finalizeValidationTest() {

		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 2L), team(2, 3L)));
		assertThrows(InvalidTeamsException.class, () -> tournamentTeamService.finalizeTeams(TOURNAMENT_ID));

		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 2L)));
		assertThrows(InvalidTeamsException.class, () -> tournamentTeamService.finalizeTeams(TOURNAMENT_ID));

		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID)).thenReturn(List.of());
		assertThrows(InvalidTeamsException.class, () -> tournamentTeamService.finalizeTeams(TOURNAMENT_ID));
		assertFalse(tournament.getTeamsFinalized());

		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 4L), team(2, 3L, 2L)));
		tournamentTeamService.finalizeTeams(TOURNAMENT_ID);
		assertTrue(tournament.getTeamsFinalized());
		verify(tournamentRepository).save(tournament);
	}

	@DisplayName("Should accept 2 and 3 player teams in the mixed mode")
	@Test
	void finalizeMixedTest() {

		when(handler.allowedTeamSizes(tournament)).thenReturn(TeamSizeMode.MIXED.getAllowedSizes());
		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 2L, 3L), team(2, 4L)));
		assertThrows(InvalidTeamsException.class, () -> tournamentTeamService.finalizeTeams(TOURNAMENT_ID));

		when(tournamentPlayerRepository.findByTournamentId(TOURNAMENT_ID)).thenReturn(
				List.of(tournamentPlayer(1L), tournamentPlayer(2L), tournamentPlayer(3L), tournamentPlayer(4L), tournamentPlayer(5L)));
		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 2L, 3L), team(2, 4L, 5L)));
		tournamentTeamService.finalizeTeams(TOURNAMENT_ID);
		assertTrue(tournament.getTeamsFinalized());
	}

	@DisplayName("Should finalize teams of 2 players only, an odd number of players cannot be finalized")
	@Test
	void finalizeTeamsOfTwoTest() {

		// 5 players: one of them is not in a team
		when(tournamentPlayerRepository.findByTournamentId(TOURNAMENT_ID)).thenReturn(
				List.of(tournamentPlayer(1L), tournamentPlayer(2L), tournamentPlayer(3L), tournamentPlayer(4L), tournamentPlayer(5L)));
		when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 2L), team(2, 3L, 4L)));
		assertThrows(InvalidTeamsException.class, () -> tournamentTeamService.finalizeTeams(TOURNAMENT_ID));

		// a team of 3 is rejected as a draft
		List<TournamentTeam> tooBig = List.of(team(1, 1L, 2L, 3L), team(2, 4L));
		assertThrows(InvalidTeamsException.class, () -> tournamentTeamService.saveTeams(TOURNAMENT_ID, tooBig));
		assertFalse(tournament.getTeamsFinalized());
	}

	@DisplayName("Should delete draft teams")
	@Test
	void deleteDraftTest() {

		tournament.getTeams().add(team(1, 1L, 2L));
		tournamentTeamService.deleteTeams(TOURNAMENT_ID);
		assertThat(tournament.getTeams()).isEmpty();
		verify(tournamentRepository).save(tournament);
	}

	static TournamentTeam team(int number, Long... playerIds) {

		var team = new TournamentTeam();
		team.setId((long) number);
		team.setTeamNumber(number);
		team.setPlayers(new ArrayList<>());
		for (int i = 0; i < playerIds.length; i++) {
			var teamPlayer = new TournamentTeamPlayer();
			teamPlayer.setTeam(team);
			teamPlayer.setPlayerId(playerIds[i]);
			teamPlayer.setPlayerOrder(i);
			teamPlayer.setTournamentId(TOURNAMENT_ID);
			teamPlayer.setNick("nick" + playerIds[i]);
			team.getPlayers().add(teamPlayer);
		}
		return team;
	}

	static TournamentPlayer tournamentPlayer(Long playerId) {

		var tournamentPlayer = new TournamentPlayer();
		tournamentPlayer.setPlayerId(playerId);
		tournamentPlayer.setTournamentId(TOURNAMENT_ID);
		tournamentPlayer.setNick("nick" + playerId);
		tournamentPlayer.setWhs(10f * playerId);
		tournamentPlayer.setSex(false);
		return tournamentPlayer;
	}

	static void loginAs(Long playerId) {
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(playerId.toString(), null, List.of()));
	}
}
