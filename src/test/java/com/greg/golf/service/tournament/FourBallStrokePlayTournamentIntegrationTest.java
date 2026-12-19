package com.greg.golf.service.tournament;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.greg.golf.entity.CourseTee;
import com.greg.golf.entity.Player;
import com.greg.golf.entity.Round;
import com.greg.golf.entity.ScoreCard;
import com.greg.golf.entity.Tournament;
import com.greg.golf.entity.TournamentPlayer;
import com.greg.golf.entity.TournamentRound;
import com.greg.golf.entity.TournamentTeam;
import com.greg.golf.entity.TournamentTeamPlayer;
import com.greg.golf.entity.helpers.Common;
import com.greg.golf.repository.CourseRepository;
import com.greg.golf.repository.PlayerRepository;
import com.greg.golf.repository.PlayerRoundRepository;
import com.greg.golf.repository.RoundRepository;
import com.greg.golf.repository.TournamentRepository;
import com.greg.golf.repository.TournamentRoundRepository;
import com.greg.golf.security.JwtRequestFilter;
import com.greg.golf.service.CourseService;
import com.greg.golf.service.EmailServiceImpl;
import com.greg.golf.service.TournamentService;
import com.greg.golf.service.tournament.TeamRoundInput.PlayerHoles;
import com.greg.golf.util.GolfPostgresqlContainer;

/**
 * Four Ball Stroke Play tournament flow on PostgreSQL: creation, teams, team rounds on behalf with the per player
 * details (table tournament_round_player), their edition and removal, adding an existing round and the tournament
 * deletion. The test methods are not transactional, so the flushes and the database constraints are exercised as in
 * production.
 */
@SpringBootTest
@Testcontainers
class FourBallStrokePlayTournamentIntegrationTest {

	private static final long OWNER = 1L;
	private static final float ALLOWANCE = 0.85f;

	@SuppressWarnings("unused")
	@MockitoBean
	private JwtRequestFilter jwtRequestFilter;

	@SuppressWarnings("unused")
	@MockitoBean
	private EmailServiceImpl emailService;

	@Container
	public static GolfPostgresqlContainer postgreSQLContainer = GolfPostgresqlContainer.getInstance();

	@Autowired
	private TournamentService tournamentService;
	@Autowired
	private TournamentTeamService tournamentTeamService;
	@Autowired
	private TournamentRepository tournamentRepository;
	@Autowired
	private PlayerRepository playerRepository;
	@Autowired
	private PlayerRoundRepository playerRoundRepository;
	@Autowired
	private RoundRepository roundRepository;
	@Autowired
	private CourseRepository courseRepository;
	@Autowired
	private CourseService courseService;
	@Autowired
	private JdbcTemplate jdbcTemplate;
	@Autowired
	private TournamentRoundRepository tournamentRoundRepository;
	@Autowired
	private TransactionTemplate transactionTemplate;

	private Long tournamentId;
	private final List<Long> players = new ArrayList<>();
	private final List<Long> rounds = new ArrayList<>();
	private CourseTee tee;
	private int par;

	@BeforeEach
	void setUp() {

		loginAs(OWNER);
		for (int i = 0; i < 4; i++) {
			var player = new Player();
			player.setNick("fb" + System.nanoTime() % 100000000 + i);
			player.setPassword("welcome");
			player.setWhs(10f * (i + 1));
			player.setSex(Common.PLAYER_SEX_MALE);
			player.setType(Common.TYPE_PLAYER_LOCAL);
			player.setRole(Common.ROLE_PLAYER_REGULAR);
			player.setModified(false);
			players.add(playerRepository.save(player).getId());
		}

		tee = courseService.getTees(1L)
				.stream()
				.filter(t -> t.getTeeType() == Common.TEE_TYPE_18 && !t.getSex())
				.findFirst()
				.orElseThrow();
		par = courseRepository.findById(1L).orElseThrow().getPar();

		tournamentId = tournamentService.addTournament(newTournament(ALLOWANCE)).getId();

		players.forEach(playerId -> {
			var tournamentPlayer = new TournamentPlayer();
			tournamentPlayer.setTournamentId(tournamentId);
			tournamentPlayer.setPlayerId(playerId);
			tournamentService.addPlayer(tournamentPlayer);
		});
	}

	@AfterEach
	void tearDown() {

		loginAs(OWNER);
		if (tournamentRepository.existsById(tournamentId)) {
			tournamentService.deleteTournament(tournamentId);
		}
		rounds.forEach(roundRepository::deleteById);
		players.forEach(playerRepository::deleteById);
		SecurityContextHolder.clearContext();
	}

	@DisplayName("Should store the allowance and fix the team size and the max playing HCP, rejecting other allowances")
	@Test
	void createTournamentTest() {

		var stored = tournamentRepository.findById(tournamentId).orElseThrow();
		assertEquals(TournamentType.FOUR_BALL_STROKE_PLAY.getCode(), stored.getType());
		assertEquals(ALLOWANCE, stored.getPlayHcpMultiplayer());
		assertEquals(TeamSizeMode.TWO.getCode(), stored.getTeamSizeMode());
		assertEquals(54, stored.getMaxPlayHcp());
		assertFalse(stored.getTeamsFinalized());

		var invalid = newTournament(0.75f);
		assertThrows(IllegalArgumentException.class, () -> tournamentService.addTournament(invalid));
	}

	@DisplayName("Should accept teams of 2 players only and finalize only when all players are in a team")
	@Test
	void teamsTest() {

		var tooBig = List.of(team(1, 0, 1, 2), team(2, 3));
		assertThrows(RuntimeException.class, () -> tournamentTeamService.saveTeams(tournamentId, tooBig));

		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 1), team(2, 2)));
		assertThrows(RuntimeException.class, () -> tournamentTeamService.finalizeTeams(tournamentId));

		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 3), team(2, 1, 2)));
		tournamentTeamService.finalizeTeams(tournamentId);
		assertTrue(tournamentRepository.findById(tournamentId).orElseThrow().getTeamsFinalized());
	}

	@DisplayName("Should add, edit and remove team rounds and keep the player details of the rounds")
	@Test
	void teamRoundsTest() {

		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 1), team(2, 2, 3)));
		tournamentTeamService.finalizeTeams(tournamentId);
		var teams = tournamentTeamService.getTeams(tournamentId).teams();

		var round1 = tournamentService.addTeamRoundOnBehalf(tournamentId, teams.get(0).getId(),
				input(Collections.nCopies(18, 5), Collections.nCopies(18, 6), 0, 1));
		rounds.add(round1.getRoundId().longValue());
		assertEquals(90, round1.getStrokesBrutto());
		assertTrue(round1.getStrokes());
		assertThat(round1.getStrokesNetto()).isLessThan(90);
		assertEquals(0, round1.getPlayingHcp());
		assertPlayerDetails(round1);
		assertEquals(2, countPlayerDetails(round1));

		var pickedUp = new ArrayList<>(Collections.nCopies(18, 5));
		pickedUp.set(0, Common.HOLE_GIVEN_UP);
		// both players picked up on the first hole: the round is not counted in Strokes Net
		var round2 = tournamentService.addTeamRoundOnBehalf(tournamentId, teams.get(1).getId(),
				input(pickedUp, pickedUp, 2, 3));
		rounds.add(round2.getRoundId().longValue());
		assertFalse(round2.getStrokes());

		var playerRounds = playerRoundRepository.findByRoundIdOrderByPlayerId(round1.getRoundId().longValue()).orElseThrow();
		assertThat(playerRounds).hasSize(2).allMatch(pr -> tournamentId.equals(pr.getTournamentId()) && pr.getTeam() == 1);

		var edited = tournamentService.updateTeamRoundOnBehalf(tournamentId, teams.get(0).getId(),
				round1.getRoundId().longValue(), input(Collections.nCopies(18, 4), Collections.nCopies(18, 4), 0, 1));
		assertEquals(72, edited.getStrokesBrutto());
		// the details of the replaced round are removed with it
		assertEquals(0, countPlayerDetails(round1));
		assertEquals(2, countPlayerDetails(edited));

		// the details are loaded with the round, ordered by the position in the team
		var loaded = transactionTemplate.execute(status -> tournamentRoundRepository.findById(edited.getId())
				.orElseThrow().getPlayers().stream().map(p -> p.getPlayerId()).toList());
		assertThat(loaded).containsExactly(players.get(0), players.get(1));

		var results = tournamentService.findAllTournamentsResults(tournamentId);
		assertThat(results).hasSize(2);
		assertEquals(teams.get(0).getId(), results.getFirst().getTeam().getId());
		assertThat(results.getFirst().getPlayer()).isNull();
		assertEquals(1, results.getFirst().getPlayedRounds());
		assertEquals(edited.getStrokesNetto(), results.getFirst().getStrokesNetto());
		assertEquals(0, results.get(1).getStrokeRounds());

		tournamentService.deleteTournamentRound(results.get(1).getId(), round2.getRoundId());
		assertEquals(0, countPlayerDetails(round2));
		assertThat(tournamentService.findAllTournamentsResults(tournamentId)).hasSize(1);
		assertThat(playerRoundRepository.findByRoundIdOrderByPlayerId(round2.getRoundId().longValue()).orElseThrow())
				.allMatch(pr -> pr.getTournamentId() == null);

		tournamentService.closeTournament(tournamentId);
		tournamentService.deleteTournament(tournamentId);
		assertFalse(tournamentRepository.existsById(tournamentId));
		assertEquals(0, countPlayerDetails(edited));
	}

	@DisplayName("Should list and add an existing Four Ball Stroke Play round played by tournament teams")
	@Test
	void existingRoundTest() {

		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 1), team(2, 2, 3)));
		tournamentTeamService.finalizeTeams(tournamentId);

		var roundId = saveFourBallRound(players);
		// a round of a pair of two different teams is not applicable
		var mixedRoundId = saveFourBallRound(List.of(players.get(0), players.get(2)));

		var applicable = tournamentService.getAllPossibleRoundsForTournament(tournamentId);
		assertThat(applicable).extracting(Round::getId).containsExactly(roundId);
		assertThat(mixedRoundId).isNotEqualTo(roundId);

		// a round of two teams counts for both teams
		var added = tournamentService.addRound(tournamentId, roundId, null, true);
		assertThat(added).hasSize(2);
		added.forEach(tournamentRound -> assertEquals(2, countPlayerDetails(tournamentRound)));
		assertThat(tournamentService.getAllPossibleRoundsForTournament(tournamentId)).isEmpty();
		assertThat(tournamentService.findAllTournamentsResults(tournamentId)).hasSize(2);
	}

	private void assertPlayerDetails(TournamentRound round) {

		var details = round.getPlayers();
		assertThat(details).hasSize(2);
		assertEquals(players.get(0), details.get(0).getPlayerId());
		assertEquals(players.get(1), details.get(1).getPlayerId());
		assertEquals(10f, details.get(0).getWhs());
		assertEquals(20f, details.get(1).getWhs());
		double unrounded = 10.0 * tee.getSr() / 113 + tee.getCr() - par;
		assertEquals((int) Math.round(unrounded), details.get(0).getCourseHcp());
		assertEquals((int) Math.round(unrounded * 0.85), details.get(0).getPlayingHcp());
		assertEquals(tee.getTee(), details.get(0).getTee());
	}

	private Tournament newTournament(float allowance) {

		var tournament = new Tournament();
		tournament.setName("Four Ball Cup");
		tournament.setStartDate(Instant.now().minus(1, ChronoUnit.DAYS));
		tournament.setEndDate(Instant.now().plus(1, ChronoUnit.DAYS));
		tournament.setBestRounds(Common.ALL_ROUNDS);
		tournament.setPlayHcpMultiplayer(allowance);
		tournament.setMaxPlayHcp(18);
		tournament.setCanUpdateHcp(true);
		tournament.setPlayer(playerRepository.findById(OWNER).orElseThrow());
		tournament.setType(TournamentType.FOUR_BALL_STROKE_PLAY.getCode());
		tournament.setTeamSizeMode(TeamSizeMode.THREE.getCode());
		return tournament;
	}

	private int countPlayerDetails(TournamentRound tournamentRound) {

		return jdbcTemplate.queryForObject("select count(*) from tournament_round_player where tournament_round_id = ?",
				Integer.class, tournamentRound.getId());
	}

	private Long saveFourBallRound(List<Long> roundPlayers) {

		var round = new Round();
		round.setCourse(courseRepository.findById(1L).orElseThrow());
		round.setFormat(Common.FOUR_BALL_STROKE_PLAY_FORMAT);
		round.setMpFormat(0.75f);
		round.setRoundDate(Instant.now().minus(roundPlayers.size(), ChronoUnit.HOURS));
		round.setPlayer(new TreeSet<>());
		round.setScoreCard(new ArrayList<>());
		roundPlayers.forEach(playerId -> {
			var player = playerRepository.findById(playerId).orElseThrow();
			round.getPlayer().add(player);
			for (int hole = 1; hole <= 18; hole++) {
				var scoreCard = new ScoreCard();
				scoreCard.setRound(round);
				scoreCard.setPlayer(player);
				scoreCard.setHole(hole);
				scoreCard.setStroke(4 + hole % 2);
				scoreCard.setPats(0);
				scoreCard.setPenalty(0);
				round.getScoreCard().add(scoreCard);
			}
		});
		var roundId = roundRepository.save(round).getId();
		rounds.add(roundId);
		for (int i = 0; i < roundPlayers.size(); i++) {
			playerRoundRepository.updatePlayerRoundInfo(10f, tee.getSr(), tee.getCr(), tee.getId(), tee.getTeeType(),
					roundPlayers.get(i), roundId);
			// the online round teams: the first two players are team 1, the others team 2
			playerRoundRepository.updatePlayerRoundTeam(i < 2 ? 1 : 2, roundPlayers.get(i), roundId);
		}
		return roundId;
	}

	private TournamentTeam team(int number, int... playerIdx) {

		var team = new TournamentTeam();
		team.setTeamNumber(number);
		for (int idx : playerIdx) {
			var teamPlayer = new TournamentTeamPlayer();
			teamPlayer.setPlayerId(players.get(idx));
			team.getPlayers().add(teamPlayer);
		}
		return team;
	}

	private TeamRoundInput input(List<Integer> firstStrokes, List<Integer> secondStrokes, int firstIdx, int secondIdx) {

		Map<Long, Long> tees = new LinkedHashMap<>();
		tees.put(players.get(firstIdx), tee.getId());
		tees.put(players.get(secondIdx), tee.getId());
		Map<Long, PlayerHoles> holes = new LinkedHashMap<>();
		holes.put(players.get(firstIdx), new PlayerHoles(firstStrokes, null, null));
		holes.put(players.get(secondIdx), new PlayerHoles(secondStrokes, null, null));
		return new TeamRoundInput(1L, null, null, null, tees, holes);
	}

	private static void loginAs(Long playerId) {
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(playerId.toString(), null, List.of()));
	}
}
