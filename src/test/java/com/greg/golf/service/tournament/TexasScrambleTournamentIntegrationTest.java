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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.greg.golf.entity.CourseTee;
import com.greg.golf.entity.Player;
import com.greg.golf.entity.Round;
import com.greg.golf.entity.ScoreCard;
import com.greg.golf.entity.Tournament;
import com.greg.golf.entity.TournamentPlayer;
import com.greg.golf.entity.TournamentTeam;
import com.greg.golf.entity.TournamentTeamPlayer;
import com.greg.golf.entity.helpers.Common;
import com.greg.golf.error.TeamsFinalizedException;
import com.greg.golf.repository.CourseRepository;
import com.greg.golf.repository.PlayerRepository;
import com.greg.golf.repository.PlayerRoundRepository;
import com.greg.golf.repository.RoundRepository;
import com.greg.golf.repository.TournamentRepository;
import com.greg.golf.repository.TournamentTeamRepository;
import com.greg.golf.security.JwtRequestFilter;
import com.greg.golf.service.CourseService;
import com.greg.golf.service.EmailServiceImpl;
import com.greg.golf.service.TournamentService;
import com.greg.golf.util.GolfPostgresqlContainer;

/**
 * Texas Scramble tournament flow on PostgreSQL: the team definition (replace, finalization), team rounds on behalf,
 * their edition, adding an existing round, the results and the tournament deletion. The test methods are not
 * transactional, so the flushes and the database constraints are exercised as in production.
 */
@SpringBootTest
@Testcontainers
class TexasScrambleTournamentIntegrationTest {

	private static final long OWNER = 1L;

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
	private TournamentTeamRepository tournamentTeamRepository;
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

	private Long tournamentId;
	private final List<Long> players = new ArrayList<>();
	private final List<Long> rounds = new ArrayList<>();
	private CourseTee tee;

	@BeforeEach
	void setUp() {

		loginAs(OWNER);
		for (int i = 0; i < 4; i++) {
			var player = new Player();
			player.setNick("texas" + System.nanoTime() % 100000000 + i);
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

		var tournament = new Tournament();
		tournament.setName("Texas Cup");
		tournament.setStartDate(Instant.now().minus(1, ChronoUnit.DAYS));
		tournament.setEndDate(Instant.now().plus(1, ChronoUnit.DAYS));
		tournament.setBestRounds(Common.ALL_ROUNDS);
		tournament.setPlayHcpMultiplayer(0.75f);
		tournament.setMaxPlayHcp(18);
		tournament.setCanUpdateHcp(true);
		tournament.setPlayer(playerRepository.findById(OWNER).orElseThrow());
		tournament.setType(TournamentType.TEXAS_SCRAMBLE.getCode());
		tournament.setTeamSizeMode(TeamSizeMode.TWO.getCode());
		tournamentId = tournamentService.addTournament(tournament).getId();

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

	@DisplayName("Should define, replace and finalize the teams and enforce the visibility and the restrictions")
	@Test
	void teamDefinitionTest() {

		var stored = tournamentRepository.findById(tournamentId).orElseThrow();
		// the handicap parameters are fixed by the format
		assertEquals(1f, stored.getPlayHcpMultiplayer());
		assertEquals(54, stored.getMaxPlayHcp());

		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 1), team(2, 2, 3)));
		// replacing with the same team numbers and players must not violate the unique constraints
		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 2), team(2, 1, 3)));

		var teams = tournamentTeamService.getTeams(tournamentId).teams();
		assertThat(teams).hasSize(2);
		assertThat(teams.getFirst().getPlayers()).extracting(TournamentTeamPlayer::getPlayerId)
				.containsExactly(players.get(0), players.get(2));
		assertThat(teams.getFirst().getPlayers().getFirst().getNick()).startsWith("texas");

		loginAs(players.get(1));
		assertThat(tournamentTeamService.getTeams(tournamentId).teams()).isEmpty();

		loginAs(OWNER);
		tournamentTeamService.finalizeTeams(tournamentId);

		loginAs(players.get(1));
		assertThat(tournamentTeamService.getTeams(tournamentId).teams()).hasSize(2);

		loginAs(OWNER);
		var newPlayer = new TournamentPlayer();
		newPlayer.setTournamentId(tournamentId);
		newPlayer.setPlayerId(OWNER);
		assertThrows(TeamsFinalizedException.class, () -> tournamentService.addPlayer(newPlayer));
		var otherTeams = List.of(team(1, 0, 1));
		assertThrows(TeamsFinalizedException.class, () -> tournamentTeamService.saveTeams(tournamentId, otherTeams));
		var playerId = players.getFirst();
		assertThrows(TeamsFinalizedException.class, () -> tournamentService.deletePlayer(tournamentId, playerId));
	}

	@DisplayName("Should remove a deleted player from his draft team")
	@Test
	void deletePlayerFromDraftTest() {

		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 1), team(2, 2)));
		tournamentService.deletePlayer(tournamentId, players.get(2));
		tournamentService.deletePlayer(tournamentId, players.get(1));

		var teams = tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(tournamentId);
		assertThat(teams).hasSize(1);
		assertThat(teams.getFirst().getPlayers()).extracting(TournamentTeamPlayer::getPlayerId)
				.containsExactly(players.get(0));
	}

	@DisplayName("Should add, edit and remove team rounds and calculate the team results")
	@Test
	void teamRoundsTest() {

		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 1), team(2, 2, 3)));
		tournamentTeamService.finalizeTeams(tournamentId);
		var teams = tournamentTeamService.getTeams(tournamentId).teams();

		var round1 = tournamentService.addTeamRoundOnBehalf(tournamentId, teams.get(0).getId(),
				input(Collections.nCopies(18, 5), 0, 1));
		rounds.add(round1.getRoundId().longValue());
		assertEquals(90, round1.getStrokesBrutto());
		assertTrue(round1.getStrokes());
		assertEquals(round1.getStrokesBrutto() - round1.getPlayingHcp(), round1.getStrokesNetto());

		var pickedUp = new ArrayList<>(Collections.nCopies(18, 5));
		pickedUp.set(0, Common.HOLE_GIVEN_UP);
		var round2 = tournamentService.addTeamRoundOnBehalf(tournamentId, teams.get(1).getId(), input(pickedUp, 2, 3));
		rounds.add(round2.getRoundId().longValue());
		assertFalse(round2.getStrokes());

		// both members of the team got the round and are marked as added to the tournament
		var playerRounds = playerRoundRepository.findByRoundIdOrderByPlayerId(round1.getRoundId().longValue()).orElseThrow();
		assertThat(playerRounds).hasSize(2).allMatch(pr -> tournamentId.equals(pr.getTournamentId()) && pr.getTeam() == 1);

		var edited = tournamentService.updateTeamRoundOnBehalf(tournamentId, teams.get(0).getId(),
				round1.getRoundId().longValue(), input(Collections.nCopies(18, 4), 0, 1));
		assertEquals(72, edited.getStrokesBrutto());

		var results = tournamentService.findAllTournamentsResults(tournamentId);
		assertThat(results).hasSize(2);
		assertEquals(teams.get(0).getId(), results.getFirst().getTeam().getId());
		assertThat(results.getFirst().getPlayer()).isNull();
		assertEquals(1, results.getFirst().getPlayedRounds());
		assertEquals(72 - edited.getPlayingHcp(), results.getFirst().getStrokesNetto());
		// the team with the picked up ball has no counting round and is listed last
		assertEquals(0, results.get(1).getStrokeRounds());
		assertEquals(1, results.get(1).getPlayedRounds());

		// removing the last round of a team removes its result and releases the round
		tournamentService.deleteTournamentRound(results.get(1).getId(), round2.getRoundId());
		assertThat(tournamentService.findAllTournamentsResults(tournamentId)).hasSize(1);
		assertThat(playerRoundRepository.findByRoundIdOrderByPlayerId(round2.getRoundId().longValue()).orElseThrow())
				.allMatch(pr -> pr.getTournamentId() == null);

		tournamentService.closeTournament(tournamentId);
		tournamentService.deleteTournament(tournamentId);
		assertFalse(tournamentRepository.existsById(tournamentId));
		assertThat(tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(tournamentId)).isEmpty();
	}

	@DisplayName("Should list and add an existing Texas Scramble round played by tournament teams")
	@Test
	void existingRoundTest() {

		tournamentTeamService.saveTeams(tournamentId, List.of(team(1, 0, 1), team(2, 2, 3)));
		tournamentTeamService.finalizeTeams(tournamentId);

		var roundId = saveTexasRound();

		var applicable = tournamentService.getAllPossibleRoundsForTournament(tournamentId);
		assertThat(applicable).extracting(Round::getId).containsExactly(roundId);

		// a round of two teams counts for both teams
		var added = tournamentService.addRound(tournamentId, roundId, null, true);
		assertThat(added).hasSize(2);
		assertThat(tournamentService.getAllPossibleRoundsForTournament(tournamentId)).isEmpty();
		assertThat(tournamentService.findAllTournamentsResults(tournamentId)).hasSize(2);
	}

	private Long saveTexasRound() {

		var round = new Round();
		round.setCourse(courseRepository.findById(1L).orElseThrow());
		round.setFormat(Common.TEXAS_SCRAMBLE_FORMAT);
		round.setRoundDate(Instant.now().minus(1, ChronoUnit.HOURS));
		round.setPlayer(new TreeSet<>());
		round.setScoreCard(new ArrayList<>());
		players.forEach(playerId -> {
			var player = playerRepository.findById(playerId).orElseThrow();
			round.getPlayer().add(player);
			for (int hole = 1; hole <= 18; hole++) {
				var scoreCard = new ScoreCard();
				scoreCard.setRound(round);
				scoreCard.setPlayer(player);
				scoreCard.setHole(hole);
				scoreCard.setStroke(4);
				scoreCard.setPats(0);
				scoreCard.setPenalty(0);
				round.getScoreCard().add(scoreCard);
			}
		});
		var roundId = roundRepository.save(round).getId();
		rounds.add(roundId);
		for (int i = 0; i < players.size(); i++) {
			// the online round teams: players 1-2 are team 1, players 3-4 are team 2
			playerRoundRepository.updatePlayerRoundInfo(10f, tee.getSr(), tee.getCr(), tee.getId(), tee.getTeeType(),
					players.get(i), roundId);
			playerRoundRepository.updatePlayerRoundTeam(i < 2 ? 1 : 2, players.get(i), roundId);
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

	private TeamRoundInput input(List<Integer> strokes, int... playerIdx) {

		Map<Long, Long> tees = new LinkedHashMap<>();
		for (int idx : playerIdx) {
			tees.put(players.get(idx), tee.getId());
		}
		return new TeamRoundInput(1L, strokes, null, null, tees);
	}

	private static void loginAs(Long playerId) {
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(playerId.toString(), null, List.of()));
	}
}
