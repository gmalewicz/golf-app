package com.greg.golf.service.tournament;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.greg.golf.entity.*;
import com.greg.golf.entity.helpers.Common;
import com.greg.golf.error.*;
import com.greg.golf.repository.*;
import com.greg.golf.service.CourseService;
import com.greg.golf.service.RoundService;
import com.greg.golf.service.TournamentService;
import com.greg.golf.service.helpers.RoleVerification;

import lombok.extern.slf4j.Slf4j;

/**
 * Plumbing shared by the team tournaments (CR-08, CR-09): one result per team defined in the tournament, applicable
 * rounds, matching of a round to a team, add, edit and remove of a round, recalculation of the team result and the
 * owner, open and finalized checks. The format rules are implemented by the subclasses.
 * Called from the transactional methods of {@link TournamentService}.
 */
@Slf4j
abstract class TeamTournamentHandler implements TournamentTypeHandler {

	/** Result of a team round calculated by a team format. */
	record TeamRoundScore(int gross, int net, boolean strokes, int playingHcp, int courseHcp, float index,
			List<TournamentRoundPlayer> players) {
	}

	static final int TOURNAMENT_HOLES = 18;
	private static final Set<Integer> HOLE_NUMBERS = IntStream.rangeClosed(1, TOURNAMENT_HOLES)
			.boxed()
			.collect(Collectors.toUnmodifiableSet());
	private static final int TEAM_ON_BEHALF = 1;
	static final int DEFAULT_MAX_PLAY_HCP = 54;

	private final TournamentRepository tournamentRepository;
	private final TournamentResultRepository tournamentResultRepository;
	private final TournamentRoundRepository tournamentRoundRepository;
	private final TournamentTeamRepository tournamentTeamRepository;
	private final TournamentTeamPlayerRepository tournamentTeamPlayerRepository;
	private final TournamentPlayerRepository tournamentPlayerRepository;
	private final PlayerRoundRepository playerRoundRepository;
	private final PlayerRepository playerRepository;
	private final RoundRepository roundRepository;
	private final RoundService roundService;
	private final CourseService courseService;
	private final CourseTeeRepository courseTeeRepository;

	@SuppressWarnings("java:S107") // the dependencies of the shared team plumbing
	protected TeamTournamentHandler(TournamentRepository tournamentRepository,
			TournamentResultRepository tournamentResultRepository, TournamentRoundRepository tournamentRoundRepository,
			TournamentTeamRepository tournamentTeamRepository,
			TournamentTeamPlayerRepository tournamentTeamPlayerRepository,
			TournamentPlayerRepository tournamentPlayerRepository, PlayerRoundRepository playerRoundRepository,
			PlayerRepository playerRepository, RoundRepository roundRepository, RoundService roundService,
			CourseService courseService, CourseTeeRepository courseTeeRepository) {

		this.tournamentRepository = tournamentRepository;
		this.tournamentResultRepository = tournamentResultRepository;
		this.tournamentRoundRepository = tournamentRoundRepository;
		this.tournamentTeamRepository = tournamentTeamRepository;
		this.tournamentTeamPlayerRepository = tournamentTeamPlayerRepository;
		this.tournamentPlayerRepository = tournamentPlayerRepository;
		this.playerRoundRepository = playerRoundRepository;
		this.playerRepository = playerRepository;
		this.roundRepository = roundRepository;
		this.roundService = roundService;
		this.courseService = courseService;
		this.courseTeeRepository = courseTeeRepository;
	}

	/** Round format of the tournament rounds (Common.*_FORMAT). */
	protected abstract int roundFormat();

	/** Name of the format used in the "the round is not a ... round" message. */
	protected abstract String formatName();

	/** Throws when the scores of the round players cannot be used for the team result. */
	protected abstract void verifyRoundScores(Round round, List<Long> members);

	/** Validates the strokes, putts and penalties of the team round input. */
	protected abstract void verifyInput(TeamRoundInput input, List<Long> members);

	/** Score cards of one player of a team round built from the input, putts and penalties default to the previous ones. */
	protected abstract List<ScoreCard> buildScoreCards(Round round, Player player, TeamRoundInput input,
			Map<Integer, ScoreCard> previous);

	/** Calculates the result of the round for the team; the player rounds are in the order of the team members. */
	protected abstract TeamRoundScore score(Tournament tournament, Round round, List<PlayerRound> playerRounds,
			Map<Long, Float> whs);

	/**
	 * Tee shown on the tournament round: the tee of the first team member, as the single tee of a team that plays one
	 * ball. A format with a tee per player returns null and keeps the tees in the player details.
	 */
	protected String roundTee(List<PlayerRound> playerRounds) {
		return Optional.ofNullable(playerRounds.getFirst().getTeeId())
				.flatMap(courseTeeRepository::findById)
				.map(CourseTee::getTee)
				.orElse(null);
	}

	/** Defaults and required fields of a new tournament of the format. */
	protected abstract void applyNewTournamentDefaults(Tournament tournament);

	@Override
	public void validateNew(Tournament tournament) {
		applyNewTournamentDefaults(tournament);
		tournament.setTeamsFinalized(false);
	}

	@Override
	public boolean supportsTeams() {
		return true;
	}

	@Override
	public List<TournamentResult> getResults(Tournament tournament) {

		var results = new ArrayList<>(tournamentResultRepository.findAllByTournament(tournament));
		results.sort(resultComparator(tournament.getBestRounds()));
		return results;
	}

	/**
	 * Teams with a counting round first; for bestRounds > 0 the teams that played at least bestRounds rounds first;
	 * then Strokes Net ascending and more played rounds. Teams below bestRounds are ordered by played rounds first.
	 */
	static Comparator<TournamentResult> resultComparator(int bestRounds) {

		return (r1, r2) -> {
			int cmp = Boolean.compare(r1.getStrokeRounds() == 0, r2.getStrokeRounds() == 0);
			if (cmp != 0) {
				return cmp;
			}
			boolean incomplete1 = bestRounds != Common.ALL_ROUNDS && r1.getPlayedRounds() < bestRounds;
			boolean incomplete2 = bestRounds != Common.ALL_ROUNDS && r2.getPlayedRounds() < bestRounds;
			cmp = Boolean.compare(incomplete1, incomplete2);
			if (cmp != 0) {
				return cmp;
			}
			if (incomplete1) {
				cmp = Integer.compare(r2.getPlayedRounds(), r1.getPlayedRounds());
				return cmp == 0 ? Integer.compare(r1.getStrokesNetto(), r2.getStrokesNetto()) : cmp;
			}
			cmp = Integer.compare(r1.getStrokesNetto(), r2.getStrokesNetto());
			return cmp == 0 ? Integer.compare(r2.getPlayedRounds(), r1.getPlayedRounds()) : cmp;
		};
	}

	@Override
	public List<Round> getApplicableRounds(Tournament tournament) {

		if (tournament.getStatus() == Tournament.STATUS_CLOSE || !Boolean.TRUE.equals(tournament.getTeamsFinalized())) {
			return new ArrayList<>();
		}

		var teamMembers = tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(tournament.getId())
				.stream()
				.map(team -> (Set<Long>) new HashSet<>(memberIds(team)))
				.toList();

		var retRounds = new ArrayList<Round>();
		roundService.findByDates(tournament.getStartDate(), tournament.getEndDate())
				.stream()
				.filter(this::isRoundOfFormat)
				.forEach(round -> {
					var matchingPlayers = roundGroups(round.getId())
							.values()
							.stream()
							.filter(group -> group.stream().allMatch(pr -> pr.getTournamentId() == null))
							.map(group -> group.stream().map(PlayerRound::getPlayerId).collect(Collectors.toSet()))
							.filter(teamMembers::contains)
							.flatMap(Set::stream)
							.collect(Collectors.toSet());

					if (!matchingPlayers.isEmpty()) {
						round.setPlayer(round.getPlayer()
								.stream()
								.filter(player -> matchingPlayers.contains(player.getId()))
								.collect(Collectors.toCollection(TreeSet::new)));
						retRounds.add(round);
					}
				});

		return retRounds;
	}

	@Override
	public List<TournamentRound> addRound(Tournament tournament, Round round, Long subjectId) {

		verifyOwner(tournament, "Attempt to add a round to the tournament by unauthorized user");
		lockOpenTournament(tournament);
		verifyFinalized(tournament);

		if (!isRoundOfFormat(round)) {
			throw new RoundNotApplicableForTournamentException("the round is not a " + formatName() + " round");
		}
		if (round.getRoundDate().isBefore(tournament.getStartDate())
				|| round.getRoundDate().isAfter(tournament.getEndDate())) {
			throw new RoundNotApplicableForTournamentException("the round date is outside the tournament dates");
		}

		var teams = tournamentTeamRepository.findByTournamentIdOrderByTeamNumberAsc(tournament.getId());
		var groups = groupByTeam(playerRoundRepository.findByRoundIdForUpdate(round.getId()));

		List<TournamentTeam> teamsToAdd;
		if (subjectId != null) {
			var team = teams.stream()
					.filter(tm -> memberIds(tm).contains(subjectId))
					.findFirst()
					.orElseThrow(() -> new RoundNotApplicableForTournamentException("the player does not belong to any team"));
			var group = groups.values()
					.stream()
					.filter(grp -> grp.stream().anyMatch(pr -> pr.getPlayerId().equals(subjectId)))
					.findFirst()
					.orElseThrow(() -> new RoundNotApplicableForTournamentException("the player did not play the round"));
			verifyGroup(team, group);
			teamsToAdd = List.of(team);
		} else {
			teamsToAdd = teams.stream()
					.filter(team -> groups.values().stream().anyMatch(group -> matches(team, group)))
					.toList();
			if (teamsToAdd.isEmpty()) {
				throw new RoundNotApplicableForTournamentException("the players of the round do not match any team");
			}
		}

		return teamsToAdd.stream().map(team -> addTeamRound(tournament, round, team)).toList();
	}

	@Override
	public void removeRound(TournamentResult result, Integer roundId) {

		var tournament = result.getTournament();
		verifyOwner(tournament, "Attempt to delete tournament round by unauthorized user");
		lockOpenTournament(tournament);

		if (!detachRound(result, roundId.longValue())) {
			return;
		}

		if (tournamentRoundRepository.findByTournamentResultOrderByIdAsc(result).isEmpty()) {
			tournamentResultRepository.delete(result);
		} else {
			recalculate(tournament, result);
		}
	}

	@Override
	public void deleteResult(TournamentResult result) {

		var tournament = result.getTournament();
		verifyOwner(tournament, "Attempt to delete tournament result by unauthorized user");

		memberIds(result.getTeam()).forEach(playerId ->
				playerRoundRepository.clearTournamentForPlayer(playerId, tournament.getId()));

		tournament.getTournamentResult().removeIf(rst -> rst.getId().equals(result.getId()));
		tournamentRepository.save(tournament);
	}

	@Override
	public void beforePlayersChange(Tournament tournament) {
		if (Boolean.TRUE.equals(tournament.getTeamsFinalized())) {
			throw new TeamsFinalizedException();
		}
	}

	@Override
	public void onPlayerRemoved(Tournament tournament, Long playerId) {

		tournamentTeamPlayerRepository.findByTournamentIdAndPlayerId(tournament.getId(), playerId)
				.ifPresent(teamPlayer -> {
					var team = teamPlayer.getTeam();
					team.getPlayers().remove(teamPlayer);
					if (team.getPlayers().isEmpty()) {
						tournament.getTeams().remove(team);
					}
					tournamentRepository.save(tournament);
				});
	}

	@Override
	public void onPlayersCleared(Tournament tournament) {
		tournament.getTeams().clear();
		tournamentRepository.save(tournament);
	}

	@Override
	public void beforeClose(Tournament tournament) {
		verifyFinalized(tournament);
	}

	@Override
	public List<TournamentResult> sortForNotification(Tournament tournament, Integer sort) {
		return getResults(tournament);
	}

	@Override
	public String notificationTemplate() {
		return "TournamentTeamResultsTemplate.html";
	}

	@Override
	public Set<Integer> supportedNotificationSorts() {
		return Set.of(TournamentService.SORT_TEAM_STR_NET);
	}

	@Override
	public TournamentRound addTeamRoundOnBehalf(Tournament tournament, Long teamId, TeamRoundInput input) {

		verifyOwner(tournament, "Attempt to add a team round on behalf by unauthorized user");
		lockOpenTournament(tournament);
		verifyFinalized(tournament);

		var team = findTeam(tournament, teamId);
		var course = courseService.getCourse(input.courseId()).orElseThrow();
		var tees = verifyTeamInput(tournament, team, course, input);

		var roundDate = Instant.now();
		if (roundDate.isBefore(tournament.getStartDate()) || roundDate.isAfter(tournament.getEndDate())) {
			throw new RoundNotApplicableForTournamentException("the round date is outside the tournament dates");
		}

		var round = new Round();
		round.setCourse(course);
		round.setFormat(roundFormat());
		round.setMpFormat(roundMpFormat(tournament));
		round.setRoundDate(roundDate);
		round.setPlayer(new TreeSet<>());
		round.setScoreCard(new ArrayList<>());

		var players = new ArrayList<Player>();
		for (var playerId : memberIds(team)) {
			var player = playerRepository.findById(playerId).orElseThrow();
			players.add(player);
			round.getPlayer().add(player);
			round.getScoreCard().addAll(buildScoreCards(round, player, input, Map.of()));
		}
		round = roundRepository.save(round);

		for (var player : players) {
			var tee = tees.get(player.getId());
			playerRoundRepository.updatePlayerRoundInfo(player.getWhs(), tee.getSr(), tee.getCr(), tee.getId(),
					tee.getTeeType(), player.getId(), round.getId());
			playerRoundRepository.updatePlayerRoundTeam(TEAM_ON_BEHALF, player.getId(), round.getId());
		}

		return addTeamRound(tournament, round, team);
	}

	@Override
	public TournamentRound updateTeamRoundOnBehalf(Tournament tournament, Long teamId, Long roundId,
			TeamRoundInput input) {

		verifyOwner(tournament, "Attempt to update a team round on behalf by unauthorized user");
		lockOpenTournament(tournament);
		verifyFinalized(tournament);

		var team = findTeam(tournament, teamId);
		var result = tournamentResultRepository.findByTournamentAndTeam(tournament, team)
				.orElseThrow(() -> new RoundNotApplicableForTournamentException("the round does not belong to the team"));
		var round = roundService.getWithPlayers(roundId).orElseThrow();
		var tees = verifyTeamInput(tournament, team, round.getCourse(), input);

		if (!detachRound(result, roundId)) {
			throw new RoundNotApplicableForTournamentException("the round does not belong to the team");
		}

		var members = memberIds(team);
		// putts and penalties of the existing cards are kept for the values missing in the request
		var previous = round.getScoreCard()
				.stream()
				.filter(scoreCard -> members.contains(scoreCard.getPlayer().getId()))
				.collect(Collectors.groupingBy(scoreCard -> scoreCard.getPlayer().getId(),
						Collectors.toMap(ScoreCard::getHole, Function.identity(), (first, second) -> first)));
		round.getScoreCard().removeIf(scoreCard -> members.contains(scoreCard.getPlayer().getId()));
		for (var playerId : members) {
			var player = round.getPlayer()
					.stream()
					.filter(p -> p.getId().equals(playerId))
					.findFirst()
					.orElseThrow(() -> new RoundNotApplicableForTournamentException("the players of the round do not match the team"));
			round.getScoreCard().addAll(buildScoreCards(round, player, input, previous.getOrDefault(playerId, Map.of())));

			var tee = tees.get(playerId);
			var playerRound = roundService.getForPlayerRoundDetails(playerId, roundId);
			playerRound.setTeeId(tee.getId());
			playerRound.setCr(tee.getCr());
			playerRound.setSr(tee.getSr());
			playerRound.setTeeType(tee.getTeeType());
			playerRoundRepository.save(playerRound);
		}
		round = roundRepository.save(round);

		return addTeamRound(tournament, round, team);
	}

	private TournamentRound addTeamRound(Tournament tournament, Round round, TournamentTeam team) {

		var members = memberIds(team);
		verifyRoundScores(round, members);

		var whs = tournamentPlayerRepository.findByTournamentId(tournament.getId())
				.stream()
				.collect(Collectors.toMap(TournamentPlayer::getPlayerId, TournamentPlayer::getWhs));

		var playerRounds = members.stream()
				.map(playerId -> roundService.getForPlayerRoundDetails(playerId, round.getId()))
				.toList();

		var score = score(tournament, round, playerRounds, whs);

		var result = tournamentResultRepository.findByTournamentAndTeam(tournament, team)
				.orElseGet(() -> tournamentResultRepository.save(buildEmptyResult(tournament, team)));

		var tournamentRound = new TournamentRound();
		tournamentRound.setTournamentResult(result);
		tournamentRound.setCourseName(round.getCourse().getName());
		tournamentRound.setRoundId(round.getId().intValue());
		tournamentRound.setStrokesBrutto(score.gross());
		tournamentRound.setStrokesNetto(score.net());
		tournamentRound.setStrokes(score.strokes());
		tournamentRound.setStbGross(0);
		tournamentRound.setStbNet(0);
		tournamentRound.setScrDiff(0f);
		tournamentRound.setPlayingHcp(score.playingHcp());
		tournamentRound.setCourseHcp(score.courseHcp());
		tournamentRound.setHcp(score.index());
		tournamentRound.setTee(roundTee(playerRounds));
		for (var player : score.players()) {
			player.setTournamentRound(tournamentRound);
			tournamentRound.getPlayers().add(player);
		}
		tournamentRound = tournamentRoundRepository.save(tournamentRound);

		recalculate(tournament, result);

		playerRounds.forEach(playerRound -> {
			playerRound.setTournamentId(tournament.getId());
			playerRoundRepository.save(playerRound);
		});

		return tournamentRound;
	}

	/** Recalculates the totals of the team result from its rounds. */
	private void recalculate(Tournament tournament, TournamentResult result) {

		var rounds = tournamentRoundRepository.findByTournamentResultOrderByIdAsc(result);
		var counting = rounds.stream().filter(TournamentRound::getStrokes).toList();
		long limit = tournament.getBestRounds() == Common.ALL_ROUNDS ? counting.size() : tournament.getBestRounds();

		result.setPlayedRounds(rounds.size());
		result.setStrokeRounds(counting.size());
		result.setStrokesNetto(sumLowest(counting, TournamentRound::getStrokesNetto, limit));
		result.setStrokesBrutto(sumLowest(counting, TournamentRound::getStrokesBrutto, limit));
		result.setStbNet(0);
		result.setStbGross(0);
		tournamentResultRepository.save(result);
	}

	private static int sumLowest(List<TournamentRound> rounds, Function<TournamentRound, Integer> value, long limit) {
		return rounds.stream().map(value).sorted().limit(limit).reduce(0, Integer::sum);
	}

	/** Removes the round from the result and the tournament; returns false when the round is not in the result. */
	private boolean detachRound(TournamentResult result, Long roundId) {

		var tournamentRound = tournamentRoundRepository.findByTournamentResultOrderByIdAsc(result)
				.stream()
				.filter(tr -> tr.getRoundId() != null && tr.getRoundId().longValue() == roundId)
				.findFirst();

		if (tournamentRound.isEmpty()) {
			return false;
		}

		tournamentRoundRepository.delete(tournamentRound.get());

		memberIds(result.getTeam()).forEach(playerId ->
				playerRoundRepository.getForPlayerAndRound(playerId, roundId).ifPresent(playerRound -> {
					playerRound.setTournamentId(null);
					playerRoundRepository.save(playerRound);
				}));

		return true;
	}

	private Map<Long, CourseTee> verifyTeamInput(Tournament tournament, TournamentTeam team, Course course,
			TeamRoundInput input) {

		var members = memberIds(team);
		verifyInput(input, members);

		if (input.playerTees() == null || !input.playerTees().keySet().equals(new HashSet<>(members))) {
			throw new RoundNotApplicableForTournamentException("a tee must be selected for each team player");
		}

		var sexes = tournamentPlayerRepository.findByTournamentId(tournament.getId())
				.stream()
				.filter(tp -> tp.getSex() != null)
				.collect(Collectors.toMap(TournamentPlayer::getPlayerId, TournamentPlayer::getSex));

		var courseTees = course.getTees().stream().collect(Collectors.toMap(CourseTee::getId, Function.identity()));
		var tees = new HashMap<Long, CourseTee>();
		input.playerTees().forEach((playerId, teeId) -> {
			var tee = courseTees.get(teeId);
			if (tee == null || tee.getTeeType() != Common.TEE_TYPE_18) {
				throw new RoundNotApplicableForTournamentException("an 18 holes tee of the course must be selected");
			}
			if (sexes.containsKey(playerId) && !sexes.get(playerId).equals(tee.getSex())) {
				throw new RoundNotApplicableForTournamentException("the tee does not match the player sex");
			}
			tees.put(playerId, tee);
		});
		return tees;
	}

	/** Allowance stored in the new round (mpFormat), null when the format does not use it. */
	protected Float roundMpFormat(Tournament tournament) {
		return null;
	}

	/** Checks the number and the range of the values per hole; a missing optional list is accepted. */
	protected static void verifyHoles(List<Integer> values, int min, int max, String name, boolean mandatory) {

		if (values == null) {
			if (mandatory) {
				throw new RoundNotApplicableForTournamentException(name + " must be entered for 18 holes");
			}
			return;
		}
		if (values.size() != TOURNAMENT_HOLES || values.stream().anyMatch(v -> v == null || v < min || v > max)) {
			throw new RoundNotApplicableForTournamentException(name + " must be entered for 18 holes");
		}
	}

	/** Throws when a member has no stroke entered for one of the 18 holes or has more than one card for a hole. */
	protected static void verifyHolesEntered(Round round, List<Long> members) {

		members.forEach(playerId -> {
			var playedHoles = round.getScoreCard()
					.stream()
					.filter(scoreCard -> scoreCard.getPlayer().getId().equals(playerId) && scoreCard.getStroke() > 0)
					.map(ScoreCard::getHole)
					.toList();
			if (playedHoles.size() != TOURNAMENT_HOLES
					|| !new HashSet<>(playedHoles).equals(HOLE_NUMBERS)) {
				throw new TooFewHolesForTournamentException();
			}
		});
	}

	protected static List<ScoreCard> newScoreCards(Round round, Player player, List<Integer> strokes,
			List<Integer> pats, List<Integer> penalties, Map<Integer, ScoreCard> previous) {

		var scoreCards = new ArrayList<ScoreCard>();
		for (int hole = 0; hole < TOURNAMENT_HOLES; hole++) {
			var existing = previous.get(hole + 1);
			var scoreCard = new ScoreCard();
			scoreCard.setRound(round);
			scoreCard.setPlayer(player);
			scoreCard.setHole(hole + 1);
			scoreCard.setStroke(strokes.get(hole));
			scoreCard.setPats(requestedOrExisting(pats, hole, existing == null ? null : existing.getPats()));
			scoreCard.setPenalty(requestedOrExisting(penalties, hole,
					existing == null ? null : existing.getPenalty()));
			scoreCards.add(scoreCard);
		}
		return scoreCards;
	}

	// a value of the request wins, otherwise the existing one is kept (0 for a new card)
	private static int requestedOrExisting(List<Integer> requested, int hole, Integer existing) {

		if (requested != null) {
			return requested.get(hole);
		}
		return existing == null ? 0 : existing;
	}

	private TournamentTeam findTeam(Tournament tournament, Long teamId) {

		return tournamentTeamRepository.findById(teamId)
				.filter(team -> team.getTournament().getId().equals(tournament.getId()))
				.orElseThrow(() -> new InvalidTeamsException("the team does not belong to the tournament"));
	}

	/** Player rounds of the round grouped by the team number. */
	private Map<Integer, List<PlayerRound>> roundGroups(Long roundId) {

		return groupByTeam(playerRoundRepository.findByRoundIdOrderByPlayerId(roundId).orElseGet(List::of));
	}

	private static Map<Integer, List<PlayerRound>> groupByTeam(List<PlayerRound> playerRounds) {

		return playerRounds
				.stream()
				.collect(Collectors.groupingBy(pr -> Objects.requireNonNullElse(pr.getTeam(), 0)));
	}

	private static void verifyGroup(TournamentTeam team, List<PlayerRound> group) {

		var groupPlayers = group.stream().map(PlayerRound::getPlayerId).collect(Collectors.toSet());
		if (!groupPlayers.equals(new HashSet<>(memberIds(team)))) {
			throw new RoundNotApplicableForTournamentException("the players of the round do not match the team");
		}
		if (group.stream().anyMatch(pr -> pr.getTournamentId() != null)) {
			throw new RoundNotApplicableForTournamentException("the round has already been added to a tournament");
		}
	}

	private static boolean matches(TournamentTeam team, List<PlayerRound> group) {

		return group.stream().allMatch(pr -> pr.getTournamentId() == null)
				&& group.stream().map(PlayerRound::getPlayerId).collect(Collectors.toSet())
						.equals(new HashSet<>(memberIds(team)));
	}

	// serializes the changes of the tournament rounds and results, the lock is kept until the end of the transaction;
	// the status is checked under the lock, so a close committed after the tournament was loaded is not missed
	private void lockOpenTournament(Tournament tournament) {
		if (Boolean.TRUE.equals(tournamentRepository.findStatusForUpdate(tournament.getId()))) {
			throw new GeneralException();
		}
		verifyOpen(tournament);
	}

	private static TournamentResult buildEmptyResult(Tournament tournament, TournamentTeam team) {

		var result = new TournamentResult();
		result.setTournament(tournament);
		result.setTeam(team);
		result.setPlayedRounds(0);
		result.setStrokeRounds(0);
		result.setStrokesBrutto(0);
		result.setStrokesNetto(0);
		result.setStbNet(0);
		result.setStbGross(0);
		return result;
	}

	static List<Long> memberIds(TournamentTeam team) {
		return team.getPlayers().stream().map(TournamentTeamPlayer::getPlayerId).toList();
	}

	private boolean isRoundOfFormat(Round round) {
		return round.getFormat() != null && round.getFormat() == roundFormat();
	}

	private static void verifyOwner(Tournament tournament, String errorTxt) {
		RoleVerification.verifyPlayer(tournament.getPlayer().getId(), errorTxt);
	}

	private static void verifyOpen(Tournament tournament) {
		if (tournament.getStatus() == Tournament.STATUS_CLOSE) {
			throw new GeneralException();
		}
	}

	private static void verifyFinalized(Tournament tournament) {
		if (!Boolean.TRUE.equals(tournament.getTeamsFinalized())) {
			throw new TeamsNotFinalizedException();
		}
	}
}
