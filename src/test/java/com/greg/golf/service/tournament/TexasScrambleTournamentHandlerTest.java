package com.greg.golf.service.tournament;

import static com.greg.golf.service.tournament.TournamentTeamServiceTest.loginAs;
import static com.greg.golf.service.tournament.TournamentTeamServiceTest.team;
import static com.greg.golf.service.tournament.TournamentTeamServiceTest.tournamentPlayer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import com.greg.golf.entity.*;
import com.greg.golf.entity.helpers.Common;
import com.greg.golf.error.*;
import com.greg.golf.repository.*;
import com.greg.golf.service.CourseService;
import com.greg.golf.service.RoundService;

@ExtendWith(MockitoExtension.class)
class TexasScrambleTournamentHandlerTest {

	private static final long OWNER = 1L;
	private static final long TOURNAMENT_ID = 10L;
	private static final long ROUND_ID = 100L;
	private static final int PAR = 72;
	private static final Instant START = Instant.parse("2026-06-01T00:00:00Z");
	private static final Instant END = Instant.parse("2026-06-30T00:00:00Z");

	@Mock
	private TournamentRepository tournamentRepository;
	@Mock
	private TournamentResultRepository tournamentResultRepository;
	@Mock
	private TournamentRoundRepository tournamentRoundRepository;
	@Mock
	private TournamentTeamRepository tournamentTeamRepository;
	@Mock
	private TournamentTeamPlayerRepository tournamentTeamPlayerRepository;
	@Mock
	private TournamentPlayerRepository tournamentPlayerRepository;
	@Mock
	private PlayerRoundRepository playerRoundRepository;
	@Mock
	private PlayerRepository playerRepository;
	@Mock
	private RoundRepository roundRepository;
	@Mock
	private RoundService roundService;
	@Mock
	private CourseService courseService;
	@Mock
	private CourseTeeRepository courseTeeRepository;

	@InjectMocks
	private TexasScrambleTournamentHandler handler;

	private Tournament tournament;
	private final List<TournamentRound> savedRounds = new ArrayList<>();
	private final Map<Long, PlayerRound> playerRounds = new HashMap<>();

	@BeforeEach
	void setUp() {

		var owner = new Player();
		owner.setId(OWNER);
		tournament = new Tournament();
		tournament.setId(TOURNAMENT_ID);
		tournament.setPlayer(owner);
		tournament.setType(TournamentType.TEXAS_SCRAMBLE.getCode());
		tournament.setTeamSizeMode(TeamSizeMode.TWO.getCode());
		tournament.setTeamsFinalized(true);
		tournament.setStatus(Tournament.STATUS_OPEN);
		tournament.setBestRounds(Common.ALL_ROUNDS);
		tournament.setStartDate(START);
		tournament.setEndDate(END);
		tournament.setTournamentResult(new ArrayList<>());

		lenient().when(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(TOURNAMENT_ID))
				.thenReturn(List.of(team(1, 1L, 2L), team(2, 3L, 4L)));
		// WHS 10, 20, 30, 40
		lenient().when(tournamentPlayerRepository.findByTournamentId(TOURNAMENT_ID))
				.thenReturn(List.of(tournamentPlayer(1L), tournamentPlayer(2L), tournamentPlayer(3L), tournamentPlayer(4L)));
		lenient().when(tournamentResultRepository.findByTournamentAndTeam(any(), any())).thenReturn(Optional.empty());
		lenient().when(tournamentResultRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		lenient().when(tournamentRoundRepository.save(any())).thenAnswer(inv -> {
			savedRounds.add(inv.getArgument(0));
			return inv.getArgument(0);
		});
		lenient().when(tournamentRoundRepository.findByTournamentResultOrderByIdAsc(any())).thenAnswer(inv -> savedRounds);
		lenient().when(roundService.getForPlayerRoundDetails(anyLong(), anyLong()))
				.thenAnswer(inv -> playerRounds.get((Long) inv.getArgument(0)));
		loginAs(OWNER);
	}

	@AfterEach
	void tearDown() {
		SecurityContextHolder.clearContext();
	}

	@DisplayName("Should calculate the team handicap from the unrounded course handicaps")
	@Test
	void teamHandicapTest() {

		// sr 113 and cr equal to par: course handicap = WHS; 10 * 35% + 20 * 15% = 6.5 -> 7
		var handicap = TexasScrambleTournamentHandler.teamHandicap(List.of(10f, 20f), List.of(113, 113),
				List.of(72f, 72f), PAR);
		assertEquals(7, handicap.playingHcp());
		assertEquals(6.5f, handicap.index());

		// the order of the players does not matter: 20 * 15% + 10 * 35%
		assertEquals(7, TexasScrambleTournamentHandler.teamHandicap(List.of(20f, 10f), List.of(113, 113),
				List.of(72f, 72f), PAR).playingHcp());

		// 3 players: 5 * 30% + 10 * 20% + 20 * 10% = 5.5 -> 6
		assertEquals(6, TexasScrambleTournamentHandler.teamHandicap(List.of(20f, 5f, 10f), List.of(113, 113, 113),
				List.of(72f, 72f, 72f), PAR).playingHcp());

		// tee is taken into account: 10 * 130 / 113 + 73 - 72 = 12.5 and 20 -> 12.5 * 35% + 20 * 15% = 7.38 -> 7
		assertEquals(7, TexasScrambleTournamentHandler.teamHandicap(List.of(10f, 20f), List.of(130, 113),
				List.of(73f, 72f), PAR).playingHcp());
	}

	@DisplayName("Should rank teams by strokes net, teams without a counting round last")
	@Test
	void rankingAllRoundsTest() {

		var noRound = result(1, 1, 0, 0);
		var best = result(2, 1, 1, 60);
		var worse = result(3, 1, 1, 65);
		var sameNetMoreRounds = result(4, 2, 2, 65);

		var results = new ArrayList<>(List.of(noRound, worse, best, sameNetMoreRounds));
		results.sort(TexasScrambleTournamentHandler.resultComparator(Common.ALL_ROUNDS));

		assertThat(results).containsExactly(best, sameNetMoreRounds, worse, noRound);
	}

	@DisplayName("Should rank teams that played the best rounds first")
	@Test
	void rankingBestRoundsTest() {

		var complete = result(1, 2, 2, 140);
		var incompleteLow = result(2, 1, 1, 60);
		var completeBetter = result(3, 3, 3, 130);

		var results = new ArrayList<>(List.of(incompleteLow, complete, completeBetter));
		results.sort(TexasScrambleTournamentHandler.resultComparator(2));

		assertThat(results).containsExactly(completeBetter, complete, incompleteLow);
	}

	@DisplayName("Should list only the Texas Scramble rounds played by complete tournament teams")
	@Test
	void applicableRoundsTest() {

		var texas = round(ROUND_ID, Common.TEXAS_SCRAMBLE_FORMAT, START.plusSeconds(3600), 1L, 2L, 3L, 4L);
		var strokePlay = round(101L, Common.STROKE_PLAY_FORMAT, START.plusSeconds(3600), 1L, 2L);
		var partialTeam = round(102L, Common.TEXAS_SCRAMBLE_FORMAT, START.plusSeconds(3600), 1L, 3L);
		var alreadyAdded = round(103L, Common.TEXAS_SCRAMBLE_FORMAT, START.plusSeconds(3600), 1L, 2L);

		when(roundService.findByDates(START, END)).thenReturn(List.of(texas, strokePlay, partialTeam, alreadyAdded));
		// texas: team 1 matches the tournament team (1, 2), team 2 of the round (3, 4) matches too
		when(playerRoundRepository.findByRoundIdOrderByPlayerId(ROUND_ID)).thenReturn(Optional.of(List.of(
				playerRound(1L, ROUND_ID, 1), playerRound(2L, ROUND_ID, 1), playerRound(3L, ROUND_ID, 2), playerRound(4L, ROUND_ID, 2))));
		when(playerRoundRepository.findByRoundIdOrderByPlayerId(102L)).thenReturn(Optional.of(List.of(
				playerRound(1L, 102L, 1), playerRound(3L, 102L, 1))));
		var added = playerRound(2L, 103L, 1);
		added.setTournamentId(99L);
		when(playerRoundRepository.findByRoundIdOrderByPlayerId(103L)).thenReturn(Optional.of(List.of(
				playerRound(1L, 103L, 1), added)));

		var rounds = handler.getApplicableRounds(tournament);

		assertThat(rounds).containsExactly(texas);
		assertThat(texas.getPlayer()).extracting(Player::getId).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
	}

	@DisplayName("Should not list rounds before the teams are finalized or after closing")
	@Test
	void noApplicableRoundsTest() {

		tournament.setTeamsFinalized(false);
		assertThat(handler.getApplicableRounds(tournament)).isEmpty();
		tournament.setTeamsFinalized(true);
		tournament.setStatus(Tournament.STATUS_CLOSE);
		assertThat(handler.getApplicableRounds(tournament)).isEmpty();
		verify(roundService, never()).findByDates(any(), any());
	}

	@DisplayName("Should add a team round and calculate the team result")
	@Test
	void addRoundTest() {

		var round = texasRound(Collections.nCopies(18, 5));

		var tournamentRounds = handler.addRound(tournament, round, 2L);

		assertThat(tournamentRounds).hasSize(1);
		var tournamentRound = tournamentRounds.getFirst();
		// team (1, 2) with WHS 10 and 20 -> team handicap 7
		assertEquals(90, tournamentRound.getStrokesBrutto());
		assertEquals(83, tournamentRound.getStrokesNetto());
		assertEquals(7, tournamentRound.getPlayingHcp());
		assertTrue(tournamentRound.getStrokes());

		var result = tournamentRound.getTournamentResult();
		assertThat(result.getTeam().getTeamNumber()).isEqualTo(1);
		assertThat(result.getPlayer()).isNull();
		assertEquals(83, result.getStrokesNetto());
		assertEquals(1, result.getPlayedRounds());
		assertEquals(1, result.getStrokeRounds());
		assertEquals(TOURNAMENT_ID, playerRounds.get(1L).getTournamentId());
		assertEquals(TOURNAMENT_ID, playerRounds.get(2L).getTournamentId());
	}

	@DisplayName("Should count a round with a picked up ball as played but not in Strokes Net")
	@Test
	void pickedUpBallTest() {

		var strokes = new ArrayList<>(Collections.nCopies(18, 5));
		strokes.set(3, Common.HOLE_GIVEN_UP);
		var round = texasRound(strokes);

		var tournamentRound = handler.addRound(tournament, round, 1L).getFirst();

		assertFalse(tournamentRound.getStrokes());
		assertEquals(0, tournamentRound.getStrokesNetto());
		var result = tournamentRound.getTournamentResult();
		assertEquals(1, result.getPlayedRounds());
		assertEquals(0, result.getStrokeRounds());
		assertEquals(0, result.getStrokesNetto());
	}

	@DisplayName("Should sum the best rounds only")
	@Test
	void bestRoundsTest() {

		tournament.setBestRounds(1);
		var previous = new TournamentRound();
		previous.setStrokes(true);
		previous.setStrokesNetto(70);
		previous.setStrokesBrutto(77);
		savedRounds.add(previous);

		var result = handler.addRound(tournament, texasRound(Collections.nCopies(18, 5)), 1L)
				.getFirst().getTournamentResult();

		assertEquals(2, result.getPlayedRounds());
		assertEquals(2, result.getStrokeRounds());
		assertEquals(70, result.getStrokesNetto());
	}

	@DisplayName("Should reject rounds that are not applicable")
	@Test
	void notApplicableRoundTest() {

		var strokePlay = texasRound(Collections.nCopies(18, 5));
		strokePlay.setFormat(Common.STROKE_PLAY_FORMAT);
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, strokePlay, 1L));

		var outside = texasRound(Collections.nCopies(18, 5));
		outside.setRoundDate(END.plusSeconds(1));
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, outside, 1L));

		var partial = round(ROUND_ID, Common.TEXAS_SCRAMBLE_FORMAT, START.plusSeconds(60), 1L, 3L);
		when(playerRoundRepository.findByRoundIdForUpdate(ROUND_ID)).thenReturn(List.of(
				playerRound(1L, ROUND_ID, 1), playerRound(3L, ROUND_ID, 1)));
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, partial, 1L));
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, partial, null));
	}

	@DisplayName("Should reject a round whose team players have different strokes")
	@Test
	void differentTeamStrokesTest() {

		var round = texasRound(Collections.nCopies(18, 5));
		round.getScoreCard().stream()
				.filter(scoreCard -> scoreCard.getPlayer().getId().equals(2L) && scoreCard.getHole() == 1)
				.forEach(scoreCard -> scoreCard.setStroke(7));

		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, round, 1L));
		verify(tournamentRoundRepository, never()).save(any());
	}

	@DisplayName("Should reject a round whose team player has a duplicated hole")
	@Test
	void duplicatedHoleTest() {

		var round = texasRound(Collections.nCopies(18, 5));
		round.getScoreCard().stream()
				.filter(scoreCard -> scoreCard.getPlayer().getId().equals(2L) && scoreCard.getHole() == 18)
				.forEach(scoreCard -> scoreCard.setHole(1));

		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, round, 1L));
		verify(tournamentRoundRepository, never()).save(any());
	}

	@DisplayName("Should reject a round already added to a tournament")
	@Test
	void alreadyAddedRoundTest() {

		var round = texasRound(Collections.nCopies(18, 5));
		playerRounds.get(2L).setTournamentId(TOURNAMENT_ID);

		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, round, 1L));
	}

	@DisplayName("Should allow adding rounds to the owner only and after the teams are finalized")
	@Test
	void addRoundRestrictionsTest() {

		var round = texasRound(Collections.nCopies(18, 5));

		loginAs(5L);
		assertThrows(UnauthorizedException.class, () -> handler.addRound(tournament, round, 1L));

		loginAs(OWNER);
		tournament.setTeamsFinalized(false);
		assertThrows(TeamsNotFinalizedException.class, () -> handler.addRound(tournament, round, 1L));
	}

	@DisplayName("Should delete the result when its last round is removed")
	@Test
	void removeLastRoundTest() {

		var tournamentRound = handler.addRound(tournament, texasRound(Collections.nCopies(18, 5)), 1L).getFirst();
		var result = tournamentRound.getTournamentResult();
		result.setTournament(tournament);
		when(playerRoundRepository.getForPlayerAndRound(anyLong(), anyLong()))
				.thenAnswer(inv -> Optional.of(playerRounds.get((Long) inv.getArgument(0))));
		org.mockito.Mockito.doAnswer(inv -> savedRounds.remove(inv.getArgument(0)))
				.when(tournamentRoundRepository).delete(any());

		handler.removeRound(result, (int) ROUND_ID);

		verify(tournamentResultRepository).delete(result);
		assertThat(playerRounds.get(1L).getTournamentId()).isNull();
		assertThat(playerRounds.get(2L).getTournamentId()).isNull();
	}

	@DisplayName("Should keep the existing putts and penalties of the team players when an edit omits them")
	@Test
	void updateTeamRoundKeepsPuttsAndPenaltiesTest() {

		var round = texasRound(Collections.nCopies(18, 5));
		round.getScoreCard().forEach(scoreCard -> {
			scoreCard.setPats(2);
			scoreCard.setPenalty(1);
		});
		var tee = new CourseTee();
		tee.setId(50L);
		tee.setTeeType(Common.TEE_TYPE_18);
		tee.setSex(false);
		tee.setSr(113);
		tee.setCr((float) PAR);
		round.getCourse().setTees(List.of(tee));

		var team = team(1, 1L, 2L);
		team.setTournament(tournament);
		var tournamentRound = handler.addRound(tournament, round, 1L).getFirst();
		var result = tournamentRound.getTournamentResult();
		result.setTeam(team);
		when(tournamentTeamRepository.findById(1L)).thenReturn(Optional.of(team));
		when(tournamentResultRepository.findByTournamentAndTeam(tournament, team)).thenReturn(Optional.of(result));
		when(roundService.getWithPlayers(ROUND_ID)).thenReturn(Optional.of(round));
		when(roundRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(playerRoundRepository.getForPlayerAndRound(anyLong(), anyLong()))
				.thenAnswer(inv -> Optional.of(playerRounds.get((Long) inv.getArgument(0))));
		org.mockito.Mockito.doAnswer(inv -> savedRounds.remove(inv.getArgument(0)))
				.when(tournamentRoundRepository).delete(any());

		var penalties = Collections.nCopies(18, 3);
		var input = new TeamRoundInput(1L, Collections.nCopies(18, 4), null, penalties, Map.of(1L, 50L, 2L, 50L));
		handler.updateTeamRoundOnBehalf(tournament, 1L, ROUND_ID, input);

		assertThat(round.getScoreCard()).hasSize(36)
				.allSatisfy(scoreCard -> {
					assertEquals(4, scoreCard.getStroke());
					assertEquals(2, scoreCard.getPats());
					assertEquals(3, scoreCard.getPenalty());
				});
	}

	@DisplayName("Should reject a team round on behalf when the tournament does not last now")
	@Test
	void addTeamRoundOnBehalfOutsideTournamentDatesTest() {

		var course = new Course();
		var tee = new CourseTee();
		tee.setId(50L);
		tee.setTeeType(Common.TEE_TYPE_18);
		tee.setSex(false);
		course.setTees(List.of(tee));

		var team = team(1, 1L, 2L);
		team.setTournament(tournament);
		tournament.setStartDate(Instant.parse("2020-06-01T00:00:00Z"));
		tournament.setEndDate(Instant.parse("2020-06-30T00:00:00Z"));
		when(tournamentTeamRepository.findById(1L)).thenReturn(Optional.of(team));
		when(courseService.getCourse(1L)).thenReturn(Optional.of(course));

		var input = new TeamRoundInput(1L, Collections.nCopies(18, 4), null, null, Map.of(1L, 50L, 2L, 50L));

		assertThrows(RoundNotApplicableForTournamentException.class,
				() -> handler.addTeamRoundOnBehalf(tournament, 1L, input));
		verify(roundRepository, never()).save(any());
	}

	@DisplayName("Should block players changes and closing according to the finalization")
	@Test
	void finalizationRestrictionsTest() {

		assertThrows(TeamsFinalizedException.class, () -> handler.beforePlayersChange(tournament));
		assertDoesNotThrow(() -> handler.beforeClose(tournament));

		tournament.setTeamsFinalized(false);
		assertDoesNotThrow(() -> handler.beforePlayersChange(tournament));
		assertThrows(TeamsNotFinalizedException.class, () -> handler.beforeClose(tournament));
	}

	@DisplayName("Should remove a deleted player from his draft team and the team when it becomes empty")
	@Test
	void playerRemovedTest() {

		var team1 = team(1, 1L, 2L);
		var team2 = team(2, 3L);
		tournament.getTeams().addAll(List.of(team1, team2));
		when(tournamentTeamPlayerRepository.findByTournamentIdAndPlayerId(TOURNAMENT_ID, 2L))
				.thenReturn(Optional.of(team1.getPlayers().get(1)));
		when(tournamentTeamPlayerRepository.findByTournamentIdAndPlayerId(TOURNAMENT_ID, 3L))
				.thenReturn(Optional.of(team2.getPlayers().getFirst()));

		handler.onPlayerRemoved(tournament, 2L);
		handler.onPlayerRemoved(tournament, 3L);

		assertThat(tournament.getTeams()).containsExactly(team1);
		assertThat(team1.getPlayers()).extracting(TournamentTeamPlayer::getPlayerId).containsExactly(1L);
	}

	@DisplayName("Should require the team size mode and set the fixed handicap parameters")
	@Test
	void validateNewTest() {

		var newTournament = new Tournament();
		assertThrows(InvalidTeamsException.class, () -> handler.validateNew(newTournament));

		newTournament.setTeamSizeMode(TeamSizeMode.MIXED.getCode());
		newTournament.setPlayHcpMultiplayer(0.75f);
		newTournament.setMaxPlayHcp(18);
		handler.validateNew(newTournament);
		assertEquals(1f, newTournament.getPlayHcpMultiplayer());
		assertEquals(54, newTournament.getMaxPlayHcp());
	}

	private Round texasRound(List<Integer> strokes) {

		var round = round(ROUND_ID, Common.TEXAS_SCRAMBLE_FORMAT, START.plusSeconds(3600), 1L, 2L);
		round.setScoreCard(new ArrayList<>());
		round.getPlayer().forEach(player -> {
			for (int hole = 0; hole < 18; hole++) {
				var scoreCard = new ScoreCard();
				scoreCard.setHole(hole + 1);
				scoreCard.setStroke(strokes.get(hole));
				scoreCard.setPlayer(player);
				round.getScoreCard().add(scoreCard);
			}
		});
		var pr1 = playerRound(1L, ROUND_ID, 1);
		var pr2 = playerRound(2L, ROUND_ID, 1);
		playerRounds.put(1L, pr1);
		playerRounds.put(2L, pr2);
		lenient().when(playerRoundRepository.findByRoundIdOrderByPlayerId(ROUND_ID)).thenReturn(Optional.of(List.of(pr1, pr2)));
		lenient().when(playerRoundRepository.findByRoundIdForUpdate(ROUND_ID)).thenReturn(List.of(pr1, pr2));
		return round;
	}

	private static Round round(Long id, int format, Instant date, Long... playerIds) {

		var course = new Course();
		course.setName("Test course");
		course.setPar(PAR);
		var round = new Round();
		round.setId(id);
		round.setFormat(format);
		round.setRoundDate(date);
		round.setCourse(course);
		round.setPlayer(new TreeSet<>());
		for (var playerId : playerIds) {
			var player = new Player();
			player.setId(playerId);
			player.setNick("nick" + playerId);
			round.getPlayer().add(player);
		}
		return round;
	}

	private static PlayerRound playerRound(Long playerId, Long roundId, int team) {

		var playerRound = new PlayerRound();
		playerRound.setPlayerId(playerId);
		playerRound.setRoundId(roundId);
		playerRound.setTeam(team);
		playerRound.setSr(113);
		playerRound.setCr((float) PAR);
		return playerRound;
	}

	private static TournamentResult result(int team, int playedRounds, int strokeRounds, int strokesNet) {

		var result = new TournamentResult();
		result.setId((long) team);
		result.setTeam(team(team));
		result.setPlayedRounds(playedRounds);
		result.setStrokeRounds(strokeRounds);
		result.setStrokesNetto(strokesNet);
		return result;
	}
}
