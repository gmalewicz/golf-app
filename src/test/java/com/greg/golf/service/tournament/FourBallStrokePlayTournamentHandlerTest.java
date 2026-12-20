package com.greg.golf.service.tournament;

import static com.greg.golf.service.tournament.TournamentTeamServiceTest.loginAs;
import static com.greg.golf.service.tournament.TournamentTeamServiceTest.team;
import static com.greg.golf.service.tournament.TournamentTeamServiceTest.tournamentPlayer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import com.greg.golf.service.tournament.TeamRoundInput.PlayerHoles;

@ExtendWith(MockitoExtension.class)
class FourBallStrokePlayTournamentHandlerTest {

	private static final long OWNER = 1L;
	private static final long TOURNAMENT_ID = 10L;
	private static final long ROUND_ID = 100L;
	private static final int PAR = 72;
	private static final int HOLES = 18;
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
	private FourBallStrokePlayTournamentHandler handler;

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
		tournament.setType(TournamentType.FOUR_BALL_STROKE_PLAY.getCode());
		tournament.setTeamSizeMode(TeamSizeMode.TWO.getCode());
		tournament.setPlayHcpMultiplayer(0.85f);
		tournament.setMaxPlayHcp(54);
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
		lenient().when(courseTeeRepository.findById(anyLong())).thenAnswer(inv -> {
			var tee = new CourseTee();
			tee.setId(inv.getArgument(0));
			tee.setTee("tee" + inv.getArgument(0));
			return Optional.of(tee);
		});
		loginAs(OWNER);
	}

	@AfterEach
	void tearDown() {
		SecurityContextHolder.clearContext();
	}

	@DisplayName("Should resolve the type, the round format and the team size")
	@Test
	void typeTest() {

		assertEquals(TournamentType.FOUR_BALL_STROKE_PLAY, handler.type());
		assertEquals(2, TournamentType.FOUR_BALL_STROKE_PLAY.getCode());
		assertEquals(Common.FOUR_BALL_STROKE_PLAY_FORMAT, handler.roundFormat());
		assertTrue(handler.supportsTeams());
		assertThat(handler.allowedTeamSizes(tournament)).containsExactly(2);
		tournament.setTeamSizeMode(TeamSizeMode.MIXED.getCode());
		assertThat(handler.allowedTeamSizes(tournament)).containsExactlyInAnyOrder(2, 3);
		tournament.setTeamSizeMode(TeamSizeMode.TWO.getCode());
		assertThat(handler.supportedNotificationSorts()).containsExactly(5);
		assertEquals("TournamentTeamResultsTemplate.html", handler.notificationTemplate());
	}

	@DisplayName("Should calculate the playing handicap from the unrounded course handicap rounded once")
	@Test
	void playingHcpTest() {

		// sr 113 and cr equal to par: course handicap = WHS
		assertEquals(10, playingHcp(10, 1));
		assertEquals(9, playingHcp(10, 0.9));
		assertEquals(9, playingHcp(10, 0.85));
		// 12.5 * 85% = 10.625
		assertEquals(11, playingHcp(12.5, 0.85));
		// the allowance is stored as float: 5 * 0.9f must still be 4.5, which rounds up
		assertEquals(5, FourBallStrokePlayTournamentHandler.playingHcp(
				FourBallStrokePlayTournamentHandler.unroundedCourseHcp(5f, 113, 72f, PAR),
				FourBallStrokePlayTournamentHandler.toDecimal(0.9f)));

		// 10 * 130 / 113 + 73 - 72 = 12.504: rounding once gives 11, rounding the course handicap first would give 12
		var unrounded = FourBallStrokePlayTournamentHandler.unroundedCourseHcp(10f, 130, 73f, PAR);
		assertEquals(13, FourBallStrokePlayTournamentHandler.round(unrounded));
		assertEquals(11, FourBallStrokePlayTournamentHandler.playingHcp(unrounded, new BigDecimal("0.9")));

		// a negative playing handicap
		assertEquals(-4, playingHcp(-5, 0.85));

		// WHS -4.6, slope 113, rating 67.1, par 72 is exactly -9.5, which rounds towards positive infinity as Math.round
		var tie = FourBallStrokePlayTournamentHandler.unroundedCourseHcp(-4.6f, 113, 67.1f, PAR);
		assertEquals(0, new BigDecimal("-9.5").compareTo(tie));
		assertEquals(-9, FourBallStrokePlayTournamentHandler.playingHcp(tie, BigDecimal.ONE));
	}

	private static int playingHcp(double unrounded, double allowance) {
		return FourBallStrokePlayTournamentHandler.playingHcp(BigDecimal.valueOf(unrounded),
				BigDecimal.valueOf(allowance));
	}

	@DisplayName("Should distribute the handicap strokes over the holes by the stroke index")
	@Test
	void holeHandicapsTest() {

		var si = IntStream.rangeClosed(1, HOLES).boxed().toList();

		assertArrayEquals(filled(0), FourBallStrokePlayTournamentHandler.holeHandicaps(0, si));
		assertArrayEquals(filled(1), FourBallStrokePlayTournamentHandler.holeHandicaps(18, si));
		assertArrayEquals(filled(2), FourBallStrokePlayTournamentHandler.holeHandicaps(36, si));

		// 40 = 2 * 18 + 4: two strokes everywhere and the third on the holes with the stroke index 1..4
		var more = FourBallStrokePlayTournamentHandler.holeHandicaps(40, si);
		assertEquals(40, IntStream.of(more).sum());
		assertArrayEquals(new int[] {3, 3, 3, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2}, more);

		// the stroke index is not the hole number
		var reversed = IntStream.rangeClosed(1, HOLES).map(i -> HOLES + 1 - i).boxed().toList();
		var five = FourBallStrokePlayTournamentHandler.holeHandicaps(5, reversed);
		assertEquals(5, IntStream.of(five).sum());
		assertArrayEquals(new int[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1}, five);

		// as on the frontend: -5 gives -1 on every hole and +1 back on the holes with the stroke index up to 13
		var negative = FourBallStrokePlayTournamentHandler.holeHandicaps(-5, si);
		assertEquals(-5, IntStream.of(negative).sum());
		assertArrayEquals(new int[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, -1, -1, -1}, negative);
	}

	@DisplayName("Should take the better net score of the team players on every hole")
	@Test
	void bestBallOrdinaryTest() {

		var best = FourBallStrokePlayTournamentHandler.bestBallScore(
				new int[][] {strokes(5), strokes(6)}, new int[][] {filled(0), filled(0)});

		assertEquals(new FourBallStrokePlayTournamentHandler.BestBallScore(90, 90, true), best);

		// player 2 is better on the first 3 holes, player 1 on the others; handicap strokes: 1 on every hole for player 2
		var first = strokes(5);
		var second = strokes(6);
		for (int hole = 0; hole < 3; hole++) {
			second[hole] = 4;
		}
		best = FourBallStrokePlayTournamentHandler.bestBallScore(new int[][] {first, second},
				new int[][] {filled(0), filled(1)});
		// holes 1-3: 4 - 1 = 3 (gross 4); holes 4-18: player 1 5 vs player 2 6 - 1 = 5 -> tie, the lower gross 5
		assertEquals(3 * 3 + 15 * 5, best.net());
		assertEquals(3 * 4 + 15 * 5, best.gross());
		assertTrue(best.strokes());
	}

	@DisplayName("Should count the lower gross when the net scores of a hole are equal")
	@Test
	void bestBallTieTest() {

		// player 1: 4 - 0 = 4, player 2: 5 - 1 = 4
		var best = FourBallStrokePlayTournamentHandler.bestBallScore(
				new int[][] {strokes(4), strokes(5)}, new int[][] {filled(0), filled(1)});

		assertEquals(72, best.net());
		assertEquals(72, best.gross());

		// the other way round
		best = FourBallStrokePlayTournamentHandler.bestBallScore(
				new int[][] {strokes(5), strokes(4)}, new int[][] {filled(1), filled(0)});
		assertEquals(72, best.net());
		assertEquals(72, best.gross());
	}

	@DisplayName("Should skip a player that picked up the ball and exclude a hole where both picked up")
	@Test
	void bestBallPickedUpTest() {

		var first = strokes(5);
		var second = strokes(6);
		first[2] = Common.HOLE_GIVEN_UP;

		var best = FourBallStrokePlayTournamentHandler.bestBallScore(new int[][] {first, second},
				new int[][] {filled(0), filled(0)});
		// hole 3 is counted with the net of the second player
		assertEquals(17 * 5 + 6, best.net());
		assertEquals(17 * 5 + 6, best.gross());
		assertTrue(best.strokes());

		second[2] = Common.HOLE_GIVEN_UP;
		best = FourBallStrokePlayTournamentHandler.bestBallScore(new int[][] {first, second},
				new int[][] {filled(0), filled(0)});
		// hole 3 is excluded, the other holes still count
		assertTrue(best.strokes());
		assertEquals(17 * 5, best.net());
		assertEquals(17 * 5, best.gross());

		var allPickedUp = filled(Common.HOLE_GIVEN_UP);
		best = FourBallStrokePlayTournamentHandler.bestBallScore(new int[][] {allPickedUp, allPickedUp},
				new int[][] {filled(0), filled(0)});
		assertFalse(best.strokes());
		assertEquals(0, best.net());
		assertEquals(0, best.gross());
	}

	@DisplayName("Should count a hole only when all players entered a score")
	@Test
	void bestBallNotEnteredTest() {

		var first = strokes(5);
		var second = strokes(6);
		second[0] = 0;

		var best = FourBallStrokePlayTournamentHandler.bestBallScore(new int[][] {first, second},
				new int[][] {filled(0), filled(0)});

		assertEquals(17 * 5, best.net());
		assertTrue(best.strokes());
	}

	@DisplayName("Should accept the allowances 100%, 90% and 85% only, keep the team size and fix the max playing HCP")
	@Test
	void validateNewTest() {

		for (var allowance : List.of(1f, 0.9f, 0.85f)) {
			var newTournament = new Tournament();
			newTournament.setPlayHcpMultiplayer(allowance);
			newTournament.setTeamSizeMode(3);
			newTournament.setMaxPlayHcp(18);
			newTournament.setTeamsFinalized(true);

			handler.validateNew(newTournament);

			assertEquals(allowance, newTournament.getPlayHcpMultiplayer());
			assertEquals(TeamSizeMode.MIXED.getCode(), newTournament.getTeamSizeMode());
			assertEquals(54, newTournament.getMaxPlayHcp());
			assertFalse(newTournament.getTeamsFinalized());
		}

		// teams of 2 players when the team size is not provided
		var withoutMode = new Tournament();
		withoutMode.setPlayHcpMultiplayer(0.9f);
		handler.validateNew(withoutMode);
		assertEquals(TeamSizeMode.TWO.getCode(), withoutMode.getTeamSizeMode());

		var invalidMode = new Tournament();
		invalidMode.setPlayHcpMultiplayer(0.9f);
		invalidMode.setTeamSizeMode(9);
		assertThrows(InvalidTeamsException.class, () -> handler.validateNew(invalidMode));

		for (var allowance : new Float[] {0.75f, 0.8f, 0f, 1.1f, null}) {
			var invalid = new Tournament();
			invalid.setPlayHcpMultiplayer(allowance);
			assertThrows(IllegalArgumentException.class, () -> handler.validateNew(invalid));
		}
	}

	@DisplayName("Should list only the Four Ball Stroke Play rounds played by the teams of the tournament")
	@Test
	void applicableRoundsTest() {

		var oneTeam = round(ROUND_ID, Common.FOUR_BALL_STROKE_PLAY_FORMAT, START.plusSeconds(3600), 1L, 2L);
		var twoTeams = round(101L, Common.FOUR_BALL_STROKE_PLAY_FORMAT, START.plusSeconds(3600), 1L, 2L, 3L, 4L);
		var threePlayers = round(102L, Common.FOUR_BALL_STROKE_PLAY_FORMAT, START.plusSeconds(3600), 1L, 2L, 3L);
		var mixedTeams = round(103L, Common.FOUR_BALL_STROKE_PLAY_FORMAT, START.plusSeconds(3600), 1L, 3L);
		var alreadyAdded = round(104L, Common.FOUR_BALL_STROKE_PLAY_FORMAT, START.plusSeconds(3600), 1L, 2L);
		var texas = round(105L, Common.TEXAS_SCRAMBLE_FORMAT, START.plusSeconds(3600), 1L, 2L);
		var strokePlay = round(106L, Common.STROKE_PLAY_FORMAT, START.plusSeconds(3600), 1L, 2L);
		var fourBallMatchPlay = round(107L, Common.FOUR_BALL_MATCH_PLAY_FORMAT, START.plusSeconds(3600), 1L, 2L);

		when(roundService.findByDates(START, END)).thenReturn(List.of(oneTeam, twoTeams, threePlayers, mixedTeams,
				alreadyAdded, texas, strokePlay, fourBallMatchPlay));
		when(playerRoundRepository.findByRoundIdOrderByPlayerId(ROUND_ID)).thenReturn(Optional.of(List.of(
				playerRound(1L, ROUND_ID, 1), playerRound(2L, ROUND_ID, 1))));
		when(playerRoundRepository.findByRoundIdOrderByPlayerId(101L)).thenReturn(Optional.of(List.of(
				playerRound(1L, 101L, 1), playerRound(2L, 101L, 1), playerRound(3L, 101L, 2), playerRound(4L, 101L, 2))));
		// all three players in one team group
		when(playerRoundRepository.findByRoundIdOrderByPlayerId(102L)).thenReturn(Optional.of(List.of(
				playerRound(1L, 102L, 1), playerRound(2L, 102L, 1), playerRound(3L, 102L, 1))));
		// players of two different tournament teams in one round team
		when(playerRoundRepository.findByRoundIdOrderByPlayerId(103L)).thenReturn(Optional.of(List.of(
				playerRound(1L, 103L, 1), playerRound(3L, 103L, 1))));
		var added = playerRound(2L, 104L, 1);
		added.setTournamentId(99L);
		when(playerRoundRepository.findByRoundIdOrderByPlayerId(104L)).thenReturn(Optional.of(List.of(
				playerRound(1L, 104L, 1), added)));

		var rounds = handler.getApplicableRounds(tournament);

		assertThat(rounds).containsExactly(oneTeam, twoTeams);
		assertThat(twoTeams.getPlayer()).extracting(Player::getId).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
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

	@DisplayName("Should add a round, calculate the best ball result and store the player details")
	@Test
	void addRoundTest() {

		// WHS 10 and 20, allowance 85%: playing HCP 9 (8.5) and 17; the holes have the stroke index equal to the number
		var round = fourBallRound(strokes(5), strokes(6));

		var tournamentRounds = handler.addRound(tournament, round, 2L);

		assertThat(tournamentRounds).hasSize(1);
		var tournamentRound = tournamentRounds.getFirst();
		// player 1: net 4 on holes 1-9 and 5 on holes 10-18; player 2 never better than a tie with the lower gross of player 1
		assertEquals(90, tournamentRound.getStrokesBrutto());
		assertEquals(9 * 4 + 9 * 5, tournamentRound.getStrokesNetto());
		assertTrue(tournamentRound.getStrokes());
		assertEquals(0, tournamentRound.getPlayingHcp());
		assertEquals(0, tournamentRound.getCourseHcp());
		assertEquals(0f, tournamentRound.getHcp());
		// the tees of the players are in the player details only
		assertNull(tournamentRound.getTee());

		var result = tournamentRound.getTournamentResult();
		assertThat(result.getTeam().getTeamNumber()).isEqualTo(1);
		assertThat(result.getPlayer()).isNull();
		assertEquals(81, result.getStrokesNetto());
		assertEquals(90, result.getStrokesBrutto());
		assertEquals(1, result.getPlayedRounds());
		assertEquals(1, result.getStrokeRounds());
		assertEquals(TOURNAMENT_ID, playerRounds.get(1L).getTournamentId());
		assertEquals(TOURNAMENT_ID, playerRounds.get(2L).getTournamentId());
	}

	@DisplayName("Should store the details of the team players with the added round")
	@Test
	void addRoundStoresPlayerDetailsTest() {

		var round = fourBallRound(strokes(5), strokes(6));

		var tournamentRound = handler.addRound(tournament, round, 2L).getFirst();

		assertThat(tournamentRound.getPlayers()).hasSize(2);
		var first = tournamentRound.getPlayers().get(0);
		var second = tournamentRound.getPlayers().get(1);
		assertEquals(1L, first.getPlayerId());
		assertEquals(1, first.getPosition());
		assertEquals(10f, first.getWhs());
		assertEquals(10, first.getCourseHcp());
		assertEquals(9, first.getPlayingHcp());
		assertEquals("tee50", first.getTee());
		assertSame(tournamentRound, first.getTournamentRound());
		assertEquals(2L, second.getPlayerId());
		assertEquals(2, second.getPosition());
		assertEquals(20f, second.getWhs());
		assertEquals(20, second.getCourseHcp());
		assertEquals(17, second.getPlayingHcp());
		assertEquals("tee51", second.getTee());
	}

	@DisplayName("Should use the tee of each player and the tournament allowance, not the allowance of the round")
	@Test
	void differentTeesTest() {

		tournament.setPlayHcpMultiplayer(0.9f);
		var round = fourBallRound(strokes(5), strokes(5));
		round.setMpFormat(0.75f);
		// player 1 plays from a harder tee: 10 * 130 / 113 + 73 - 72 = 12.5 -> 11 with 90%
		playerRounds.get(1L).setSr(130);
		playerRounds.get(1L).setCr(73f);

		var tournamentRound = handler.addRound(tournament, round, 1L).getFirst();

		var first = tournamentRound.getPlayers().get(0);
		var second = tournamentRound.getPlayers().get(1);
		assertEquals(13, first.getCourseHcp());
		assertEquals(11, first.getPlayingHcp());
		// 20 * 90% = 18
		assertEquals(20, second.getCourseHcp());
		assertEquals(18, second.getPlayingHcp());
		// player 2 has one stroke on every hole: 5 - 1 = 4 on every hole
		assertEquals(72, tournamentRound.getStrokesNetto());
		assertEquals(90, tournamentRound.getStrokesBrutto());
	}

	@DisplayName("Should exclude a hole where both players picked up without discarding the other holes")
	@Test
	void pickedUpBallTest() {

		var first = strokes(5);
		var second = strokes(5);
		first[3] = Common.HOLE_GIVEN_UP;
		second[3] = Common.HOLE_GIVEN_UP;

		var tournamentRound = handler.addRound(tournament, fourBallRound(first, second), 1L).getFirst();

		assertTrue(tournamentRound.getStrokes());
		assertEquals(17 * 5, tournamentRound.getStrokesBrutto());
		var result = tournamentRound.getTournamentResult();
		assertEquals(1, result.getPlayedRounds());
		assertEquals(1, result.getStrokeRounds());
		assertThat(tournamentRound.getPlayers()).hasSize(2);
	}

	@DisplayName("Should count a round with both players picking up on all holes as played but not in Strokes Net")
	@Test
	void allPickedUpBallTest() {

		var pickedUp = filled(Common.HOLE_GIVEN_UP);

		var tournamentRound = handler.addRound(tournament, fourBallRound(pickedUp, pickedUp), 1L).getFirst();

		assertFalse(tournamentRound.getStrokes());
		assertEquals(0, tournamentRound.getStrokesNetto());
		var result = tournamentRound.getTournamentResult();
		assertEquals(1, result.getPlayedRounds());
		assertEquals(0, result.getStrokeRounds());
		assertEquals(0, result.getStrokesNetto());
		assertThat(tournamentRound.getPlayers()).hasSize(2);
	}

	@DisplayName("Should count the hole of one player that picked up with the net score of the other one")
	@Test
	void onePlayerPickedUpTest() {

		var first = strokes(5);
		first[3] = Common.HOLE_GIVEN_UP;

		var tournamentRound = handler.addRound(tournament, fourBallRound(first, strokes(6)), 1L).getFirst();

		assertTrue(tournamentRound.getStrokes());
		assertThat(tournamentRound.getStrokesBrutto()).isEqualTo(17 * 5 + 6);
	}

	@DisplayName("Should sum the best rounds only")
	@Test
	void bestRoundsTest() {

		tournament.setBestRounds(1);
		var previous = new TournamentRound();
		previous.setStrokes(true);
		previous.setStrokesNetto(60);
		previous.setStrokesBrutto(70);
		savedRounds.add(previous);

		var result = handler.addRound(tournament, fourBallRound(strokes(5), strokes(6)), 1L)
				.getFirst().getTournamentResult();

		assertEquals(2, result.getPlayedRounds());
		assertEquals(2, result.getStrokeRounds());
		assertEquals(60, result.getStrokesNetto());
		assertEquals(70, result.getStrokesBrutto());

		tournament.setBestRounds(Common.ALL_ROUNDS);
		result = handler.addRound(tournament, fourBallRound(strokes(5), strokes(6)), 1L).getFirst().getTournamentResult();
		assertEquals(60 + 81 + 81, result.getStrokesNetto());
	}

	@DisplayName("Should rank teams by strokes net, with ties and teams without a counting round last")
	@Test
	void resultsRankingTest() {

		var noRound = result(1, 1, 0, 0);
		var best = result(2, 1, 1, 60);
		var tie = result(3, 1, 1, 60);
		var tieMoreRounds = result(4, 2, 2, 60);
		var worse = result(5, 1, 1, 65);
		when(tournamentResultRepository.findAllByTournament(tournament))
				.thenReturn(List.of(noRound, worse, tie, best, tieMoreRounds));

		// the teams with equal Strokes Net share the place, the one with more rounds played is first
		var results = handler.getResults(tournament);
		assertThat(results.subList(0, 1)).containsExactly(tieMoreRounds);
		assertThat(results.subList(1, 3)).containsExactlyInAnyOrder(best, tie);
		assertThat(results.subList(3, 5)).containsExactly(worse, noRound);
	}

	@DisplayName("Should reject rounds that are not applicable")
	@Test
	void notApplicableRoundTest() {

		var strokePlay = fourBallRound(strokes(5), strokes(5));
		strokePlay.setFormat(Common.STROKE_PLAY_FORMAT);
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, strokePlay, 1L));

		var texas = fourBallRound(strokes(5), strokes(5));
		texas.setFormat(Common.TEXAS_SCRAMBLE_FORMAT);
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, texas, 1L));

		var outside = fourBallRound(strokes(5), strokes(5));
		outside.setRoundDate(END.plusSeconds(1));
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, outside, 1L));

		var threePlayers = round(ROUND_ID, Common.FOUR_BALL_STROKE_PLAY_FORMAT, START.plusSeconds(60), 1L, 2L, 3L);
		when(playerRoundRepository.findByRoundIdForUpdate(ROUND_ID)).thenReturn(List.of(
				playerRound(1L, ROUND_ID, 1), playerRound(2L, ROUND_ID, 1), playerRound(3L, ROUND_ID, 1)));
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, threePlayers, 1L));
		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, threePlayers, null));
		verify(tournamentRoundRepository, never()).save(any());
	}

	@DisplayName("Should reject a round with a player without all 18 holes")
	@Test
	void tooFewHolesTest() {

		var round = fourBallRound(strokes(5), strokes(5));
		round.getScoreCard().stream()
				.filter(scoreCard -> scoreCard.getPlayer().getId().equals(2L) && scoreCard.getHole() == 18)
				.forEach(scoreCard -> scoreCard.setStroke(0));

		assertThrows(TooFewHolesForTournamentException.class, () -> handler.addRound(tournament, round, 1L));
		verify(tournamentRoundRepository, never()).save(any());
	}

	@DisplayName("Should reject a round with 18 cards of a player that do not cover each hole once")
	@Test
	void duplicatedHoleTest() {

		var round = fourBallRound(strokes(5), strokes(5));
		// hole 18 of player 2 is replaced with a second card of hole 1
		round.getScoreCard().stream()
				.filter(scoreCard -> scoreCard.getPlayer().getId().equals(2L) && scoreCard.getHole() == 18)
				.forEach(scoreCard -> scoreCard.setHole(1));

		assertThrows(TooFewHolesForTournamentException.class, () -> handler.addRound(tournament, round, 1L));
		verify(tournamentRoundRepository, never()).save(any());
	}

	@DisplayName("Should add the same round for both teams of a round with 4 players")
	@Test
	void roundWithTwoTeamsTest() {

		var round = fourBallRound(strokes(5), strokes(5), strokes(6), strokes(6));

		var added = handler.addRound(tournament, round, null);

		assertThat(added).hasSize(2);
		assertThat(added).extracting(tr -> tr.getTournamentResult().getTeam().getTeamNumber()).containsExactly(1, 2);
	}

	@DisplayName("Should reject a round already added to a tournament")
	@Test
	void alreadyAddedRoundTest() {

		var round = fourBallRound(strokes(5), strokes(5));
		playerRounds.get(2L).setTournamentId(TOURNAMENT_ID);

		assertThrows(RoundNotApplicableForTournamentException.class, () -> handler.addRound(tournament, round, 1L));
	}

	@DisplayName("Should allow adding rounds to the owner only and after the teams are finalized")
	@Test
	void addRoundRestrictionsTest() {

		var round = fourBallRound(strokes(5), strokes(5));

		loginAs(5L);
		assertThrows(UnauthorizedException.class, () -> handler.addRound(tournament, round, 1L));
		var input = onBehalfInput(1L, 2L);
		assertThrows(UnauthorizedException.class, () -> handler.addTeamRoundOnBehalf(tournament, 1L, input));

		loginAs(OWNER);
		tournament.setTeamsFinalized(false);
		assertThrows(TeamsNotFinalizedException.class, () -> handler.addRound(tournament, round, 1L));
		assertThrows(TeamsNotFinalizedException.class, () -> handler.addTeamRoundOnBehalf(tournament, 1L, input));

		tournament.setTeamsFinalized(true);
		tournament.setStatus(Tournament.STATUS_CLOSE);
		assertThrows(GeneralException.class, () -> handler.addRound(tournament, round, 1L));
	}

	@DisplayName("Should check the status of the tournament refreshed under the lock")
	@Test
	void closedAfterLoadTest() {

		var round = fourBallRound(strokes(5), strokes(6));
		// the tournament has been closed and committed after it was loaded
		when(tournamentRepository.findStatusForUpdate(tournament.getId())).thenReturn(Tournament.STATUS_CLOSE);

		assertThrows(GeneralException.class, () -> handler.addRound(tournament, round, 1L));
		verify(tournamentRepository).findStatusForUpdate(tournament.getId());
		verify(roundService, never()).getForPlayerRoundDetails(anyLong(), anyLong());
	}

	@DisplayName("Should close the tournament only when the teams are finalized")
	@Test
	void beforeCloseTest() {

		assertDoesNotThrow(() -> handler.beforeClose(tournament));
		tournament.setTeamsFinalized(false);
		assertThrows(TeamsNotFinalizedException.class, () -> handler.beforeClose(tournament));
	}

	@DisplayName("Should delete the round with the player details when it is removed from the result")
	@Test
	void removeRoundTest() {

		var tournamentRound = handler.addRound(tournament, fourBallRound(strokes(5), strokes(6)), 1L).getFirst();
		assertThat(tournamentRound.getPlayers()).hasSize(2);
		var result = tournamentRound.getTournamentResult();
		result.setTournament(tournament);
		when(playerRoundRepository.getForPlayerAndRound(anyLong(), anyLong()))
				.thenAnswer(inv -> Optional.of(playerRounds.get((Long) inv.getArgument(0))));
		org.mockito.Mockito.doAnswer(inv -> savedRounds.remove(inv.getArgument(0)))
				.when(tournamentRoundRepository).delete(any());

		handler.removeRound(result, (int) ROUND_ID);

		// the player details are deleted with the round (cascade)
		verify(tournamentRoundRepository).delete(tournamentRound);
		verify(tournamentResultRepository).delete(result);
		assertThat(playerRounds.get(1L).getTournamentId()).isNull();
		assertThat(playerRounds.get(2L).getTournamentId()).isNull();
	}

	@DisplayName("Should create a round on behalf with the strokes and the tee of each player")
	@Test
	void addTeamRoundOnBehalfTest() {

		tournament.setStartDate(Instant.now().minus(1, ChronoUnit.DAYS));
		tournament.setEndDate(Instant.now().plus(1, ChronoUnit.DAYS));
		var team = team(1, 1L, 2L);
		team.setTournament(tournament);
		when(tournamentTeamRepository.findById(1L)).thenReturn(Optional.of(team));
		when(courseService.getCourse(1L)).thenReturn(Optional.of(course(false, false)));
		when(playerRepository.findById(anyLong())).thenAnswer(inv -> Optional.of(player(inv.getArgument(0))));
		when(roundRepository.save(any())).thenAnswer(inv -> {
			Round saved = inv.getArgument(0);
			saved.setId(ROUND_ID);
			return saved;
		});
		playerRounds.put(1L, playerRound(1L, ROUND_ID, 1));
		playerRounds.put(2L, playerRound(2L, ROUND_ID, 1));
		playerRounds.get(1L).setTeeId(50L);
		playerRounds.get(2L).setTeeId(51L);

		var input = new TeamRoundInput(1L, null, null, null, Map.of(1L, 50L, 2L, 51L),
				Map.of(1L, new PlayerHoles(asList(strokes(5)), null, Collections.nCopies(HOLES, 1)),
						2L, new PlayerHoles(asList(strokes(6)), Collections.nCopies(HOLES, 2), null)));

		var tournamentRound = handler.addTeamRoundOnBehalf(tournament, 1L, input);

		var captor = ArgumentCaptor.forClass(Round.class);
		verify(roundRepository).save(captor.capture());
		var saved = captor.getValue();
		assertEquals(Common.FOUR_BALL_STROKE_PLAY_FORMAT, saved.getFormat());
		assertEquals(0.85f, saved.getMpFormat());
		assertThat(saved.getScoreCard()).hasSize(2 * HOLES);
		assertThat(saved.getScoreCard()).filteredOn(sc -> sc.getPlayer().getId().equals(1L))
				.allSatisfy(sc -> {
					assertEquals(5, sc.getStroke());
					assertEquals(0, sc.getPats());
					assertEquals(1, sc.getPenalty());
				});
		assertThat(saved.getScoreCard()).filteredOn(sc -> sc.getPlayer().getId().equals(2L))
				.allSatisfy(sc -> {
					assertEquals(6, sc.getStroke());
					assertEquals(2, sc.getPats());
					assertEquals(0, sc.getPenalty());
				});
		verify(playerRoundRepository).updatePlayerRoundTeam(1, 1L, ROUND_ID);
		verify(playerRoundRepository).updatePlayerRoundTeam(1, 2L, ROUND_ID);
		assertEquals(81, tournamentRound.getStrokesNetto());
		assertThat(tournamentRound.getPlayers()).extracting(TournamentRoundPlayer::getPlayingHcp).containsExactly(9, 17);
	}

	@DisplayName("Should validate the input of a team round on behalf")
	@Test
	void onBehalfInputValidationTest() {

		var team = team(1, 1L, 2L);
		team.setTournament(tournament);
		when(tournamentTeamRepository.findById(1L)).thenReturn(Optional.of(team));
		when(courseService.getCourse(1L)).thenReturn(Optional.of(course(false, false)));

		// the strokes of each player are mandatory, the team strokes are not used
		var teamStrokesOnly = new TeamRoundInput(1L, Collections.nCopies(HOLES, 4), null, null, Map.of(1L, 50L, 2L, 51L));
		assertThrows(RoundNotApplicableForTournamentException.class,
				() -> handler.addTeamRoundOnBehalf(tournament, 1L, teamStrokesOnly));

		var missingPlayer = new TeamRoundInput(1L, null, null, null, Map.of(1L, 50L, 2L, 51L),
				Map.of(1L, new PlayerHoles(asList(strokes(5)), null, null)));
		assertThrows(RoundNotApplicableForTournamentException.class,
				() -> handler.addTeamRoundOnBehalf(tournament, 1L, missingPlayer));

		var shortStrokes = new TeamRoundInput(1L, null, null, null, Map.of(1L, 50L, 2L, 51L),
				Map.of(1L, new PlayerHoles(asList(strokes(5)), null, null),
						2L, new PlayerHoles(Collections.nCopies(HOLES - 1, 5), null, null)));
		assertThrows(RoundNotApplicableForTournamentException.class,
				() -> handler.addTeamRoundOnBehalf(tournament, 1L, shortStrokes));

		var outOfRange = new TeamRoundInput(1L, null, null, null, Map.of(1L, 50L, 2L, 51L),
				Map.of(1L, new PlayerHoles(asList(strokes(5)), null, null),
						2L, new PlayerHoles(Collections.nCopies(HOLES, Common.HOLE_GIVEN_UP + 1), null, null)));
		assertThrows(RoundNotApplicableForTournamentException.class,
				() -> handler.addTeamRoundOnBehalf(tournament, 1L, outOfRange));

		// a tee is needed for each team player
		var missingTee = new TeamRoundInput(1L, null, null, null, Map.of(1L, 50L), onBehalfHoles());
		assertThrows(RoundNotApplicableForTournamentException.class,
				() -> handler.addTeamRoundOnBehalf(tournament, 1L, missingTee));

		verify(roundRepository, never()).save(any());
	}

	@DisplayName("Should reject a tee that does not match the sex of the tournament player")
	@Test
	void sexMismatchTest() {

		var team = team(1, 1L, 2L);
		team.setTournament(tournament);
		when(tournamentTeamRepository.findById(1L)).thenReturn(Optional.of(team));
		// the tee 51 is a ladies tee, the tournament players are men
		when(courseService.getCourse(1L)).thenReturn(Optional.of(course(false, true)));

		var input = onBehalfInput(1L, 2L);

		assertThrows(RoundNotApplicableForTournamentException.class,
				() -> handler.addTeamRoundOnBehalf(tournament, 1L, input));
		verify(roundRepository, never()).save(any());
	}

	@DisplayName("Should replace the strokes and the tees of a round and recalculate the team result")
	@Test
	void updateTeamRoundOnBehalfTest() {

		var round = fourBallRound(strokes(5), strokes(6));
		round.getScoreCard().forEach(scoreCard -> {
			scoreCard.setPats(2);
			scoreCard.setPenalty(1);
		});
		round.getCourse().setTees(course(false, false).getTees());

		var team = team(1, 1L, 2L);
		team.setTournament(tournament);
		var tournamentRound = handler.addRound(tournament, round, 1L).getFirst();
		var result = tournamentRound.getTournamentResult();
		result.setTeam(team);
		assertEquals(81, result.getStrokesNetto());
		when(tournamentTeamRepository.findById(1L)).thenReturn(Optional.of(team));
		when(tournamentResultRepository.findByTournamentAndTeam(tournament, team)).thenReturn(Optional.of(result));
		when(roundService.getWithPlayers(ROUND_ID)).thenReturn(Optional.of(round));
		when(roundRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(playerRoundRepository.getForPlayerAndRound(anyLong(), anyLong()))
				.thenAnswer(inv -> Optional.of(playerRounds.get((Long) inv.getArgument(0))));
		org.mockito.Mockito.doAnswer(inv -> savedRounds.remove(inv.getArgument(0)))
				.when(tournamentRoundRepository).delete(any());

		var input = new TeamRoundInput(1L, null, null, null, Map.of(1L, 50L, 2L, 51L),
				Map.of(1L, new PlayerHoles(asList(strokes(4)), null, Collections.nCopies(HOLES, 3)),
						2L, new PlayerHoles(asList(strokes(7)), null, null)));
		var edited = handler.updateTeamRoundOnBehalf(tournament, 1L, ROUND_ID, input);

		// player 1: 4 - 1 = 3 on holes 1-9 and 4 on holes 10-18
		assertEquals(9 * 3 + 9 * 4, edited.getStrokesNetto());
		assertEquals(72, edited.getStrokesBrutto());
		assertThat(edited.getPlayers()).hasSize(2);
		assertEquals(1, result.getPlayedRounds());
		assertEquals(63, result.getStrokesNetto());
		assertThat(round.getScoreCard()).hasSize(2 * HOLES);
		assertThat(round.getScoreCard()).filteredOn(sc -> sc.getPlayer().getId().equals(1L)).allSatisfy(sc -> {
			assertEquals(4, sc.getStroke());
			// putts are kept when the request omits them, penalties are replaced
			assertEquals(2, sc.getPats());
			assertEquals(3, sc.getPenalty());
		});
		assertThat(round.getScoreCard()).filteredOn(sc -> sc.getPlayer().getId().equals(2L)).allSatisfy(sc -> {
			assertEquals(7, sc.getStroke());
			assertEquals(2, sc.getPats());
			assertEquals(1, sc.getPenalty());
		});
		verify(tournamentRoundRepository).delete(tournamentRound);
	}

	private Round fourBallRound(int[]... playerStrokes) {

		var playerIds = IntStream.rangeClosed(1, playerStrokes.length).mapToObj(Long::valueOf).toArray(Long[]::new);
		var round = round(ROUND_ID, Common.FOUR_BALL_STROKE_PLAY_FORMAT, START.plusSeconds(3600), playerIds);
		round.setScoreCard(new ArrayList<>());
		var prs = new ArrayList<PlayerRound>();
		int idx = 0;
		for (var player : round.getPlayer()) {
			for (int hole = 0; hole < HOLES; hole++) {
				var scoreCard = new ScoreCard();
				scoreCard.setHole(hole + 1);
				scoreCard.setStroke(playerStrokes[idx][hole]);
				scoreCard.setPlayer(player);
				round.getScoreCard().add(scoreCard);
			}
			var pr = playerRound(player.getId(), ROUND_ID, playerStrokes.length > 2 && idx > 1 ? 2 : 1);
			pr.setTeeId(50L + idx);
			playerRounds.put(player.getId(), pr);
			prs.add(pr);
			idx++;
		}
		lenient().when(playerRoundRepository.findByRoundIdOrderByPlayerId(ROUND_ID)).thenReturn(Optional.of(prs));
		lenient().when(playerRoundRepository.findByRoundIdForUpdate(ROUND_ID)).thenReturn(prs);
		return round;
	}

	private static Round round(Long id, int format, Instant date, Long... playerIds) {

		var course = new Course();
		course.setName("Test course");
		course.setPar(PAR);
		course.setHoles(holes());
		var round = new Round();
		round.setId(id);
		round.setFormat(format);
		round.setRoundDate(date);
		round.setCourse(course);
		round.setPlayer(new TreeSet<>());
		for (var playerId : playerIds) {
			round.getPlayer().add(player(playerId));
		}
		return round;
	}

	// the stroke index of a hole is its number
	private static List<Hole> holes() {

		return IntStream.rangeClosed(1, HOLES).mapToObj(number -> {
			var hole = new Hole();
			hole.setNumber(number);
			hole.setSi(number);
			hole.setPar(4);
			return hole;
		}).toList();
	}

	private static Player player(Long playerId) {

		var player = new Player();
		player.setId(playerId);
		player.setNick("nick" + playerId);
		player.setWhs(10f * playerId);
		return player;
	}

	private static Course course(boolean firstTeeLadies, boolean secondTeeLadies) {

		var course = new Course();
		course.setName("Test course");
		course.setPar(PAR);
		course.setHoles(holes());
		var tee1 = tee(50L, firstTeeLadies);
		var tee2 = tee(51L, secondTeeLadies);
		course.setTees(List.of(tee1, tee2));
		return course;
	}

	private static CourseTee tee(Long id, boolean ladies) {

		var tee = new CourseTee();
		tee.setId(id);
		tee.setTee("tee" + id);
		tee.setTeeType(Common.TEE_TYPE_18);
		tee.setSex(ladies);
		tee.setSr(113);
		tee.setCr((float) PAR);
		return tee;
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

	private static TeamRoundInput onBehalfInput(Long firstPlayer, Long secondPlayer) {
		return new TeamRoundInput(1L, null, null, null, Map.of(firstPlayer, 50L, secondPlayer, 51L), onBehalfHoles());
	}

	private static Map<Long, PlayerHoles> onBehalfHoles() {
		return Map.of(1L, new PlayerHoles(asList(strokes(5)), null, null),
				2L, new PlayerHoles(asList(strokes(6)), null, null));
	}

	private static int[] strokes(int stroke) {
		return filled(stroke);
	}

	private static int[] filled(int value) {
		var values = new int[HOLES];
		java.util.Arrays.fill(values, value);
		return values;
	}

	private static List<Integer> asList(int[] values) {
		return IntStream.of(values).boxed().toList();
	}
}
