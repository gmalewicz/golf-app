package com.greg.golf.controller;

import java.util.List;

import com.greg.golf.controller.dto.*;
import com.greg.golf.entity.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.greg.golf.service.TournamentService;
import com.greg.golf.service.tournament.TeamRoundInput;
import com.greg.golf.service.tournament.TournamentTeamService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

@Slf4j
@RestController
//@OpenAPIDefinition(tags = { @Tag(name = "Tournament API") })
public class TournamentController extends BaseController {

	private final TournamentService tournamentService;
	private final TournamentTeamService tournamentTeamService;

	public TournamentController(ModelMapper modelMapper, TournamentService tournamentService,
			TournamentTeamService tournamentTeamService) {
		super(modelMapper);
		this.tournamentService = tournamentService;
		this.tournamentTeamService = tournamentTeamService;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Return tournaments")
	@GetMapping(value = "/rest/Tournament/{pageId}")
	public List<TournamentDto> getTournaments(
			@Parameter(description = "Page id", example = "0", required = true) @PathVariable("pageId") @NotNull @PositiveOrZero Integer pageId) {

        log.info("Requested list of tournaments for page - {}", pageId);

		return mapList(tournamentService.findAllTournamentsPageable(pageId), TournamentDto.class);
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Return all tournament results")
	@GetMapping(value = "/rest/TournamentResult/{tournamentId}")
	public List<TournamentResultDto> getTournamentResult(
			@Parameter(description = "Tournament id", example = "1", required = true) @PathVariable("tournamentId") Long tournamentId) {
		log.info("Requested all tournament results sorted by played round desc and score net ascending");

		return mapList(tournamentService.findAllTournamentsResults(tournamentId), TournamentResultDto.class);

	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Return all rounds that can be added to tournament")
	@GetMapping(value = "/rest/TournamentRounds/{tournamentId}")
	public List<LimitedRoundWithPlayersDto> getTournamentRounds(
			@Parameter(description = "Tournament id", example = "1", required = true) @PathVariable("tournamentId") Long tournamentId) {
		log.info("Requested rounds for tournament");
		return mapList(tournamentService.getAllPossibleRoundsForTournament(tournamentId), LimitedRoundWithPlayersDto.class);
	}

	@SuppressWarnings("SameReturnValue")
	@Tag(name = "Tournament API")
	@Operation(summary = "Adds round to tournament")
	@PostMapping(value = "/rest/TournamentRound/{tournamentId}/{playerId}")
	public HttpStatus addRoundToTournament(
			@Parameter(description = "Tournament id", example = "1", required = true) @PathVariable("tournamentId") Long tournamentId,
			@Parameter(description = "Player id", example = "1", required = true) @PathVariable("playerId") Long playerId,
			@Parameter(description = "Round object", required = true) @RequestBody LimitedRoundDto limitedRoundDto) {

        log.info("trying to add round {} to tournament id : {} and player id: {}", limitedRoundDto.getId(), tournamentId, playerId);
		tournamentService.addRound(tournamentId, limitedRoundDto.getId(), playerId, true);
		log.info("Round added");

		return HttpStatus.OK;
	}

	@SuppressWarnings("SameReturnValue")
	@Tag(name = "Tournament API")
	@Operation(summary = "Add tournament")
	@PostMapping(value = "/rest/Tournament")
	public HttpStatus addTournament(
			@Parameter(description = "Tournament object", required = true) @RequestBody @Valid TournamentDto tournamentDto) {

        log.info("trying to add tournament: {}", tournamentDto);

		tournamentService.addTournament(modelMapper.map(tournamentDto, Tournament.class));

		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Return all rounds for a player belonging to the tournament")
	@GetMapping(value = "/rest/TournamentResultRound/{resultId}")
	public List<TournamentRound> getResultRounds(
			@Parameter(description = "Tournament result id", example = "1", required = true) @PathVariable("resultId") Long resultId) {
		log.info("Requested round details for tournament");
		return tournamentService.getTournamentRoundsForResult(resultId);
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Adds round on behalf of the player to tournament")
	@PostMapping(value = "/rest/TournamentRoundOnBehalf/{tournamentId}")
	// @ApiResponse(responseCode = "500", description="Failed to send an email")
	public TournamentRound addRoundOnBehalf(
			@Parameter(description = "Tournament id", example = "1", required = true) @PathVariable("tournamentId") Long tournamentId,
			@Parameter(description = "Round object", required = true) @RequestBody RoundDto roundDto) {

        log.info("trying to add round on behalf to tournament: {} and round: {}", tournamentId, roundDto);
		var tournamentRound = tournamentService.addRoundOnBehalf(tournamentId, modelMapper.map(roundDto, Round.class));
		log.debug("Round added");

		return tournamentRound;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Delete player round from tournament")
	@DeleteMapping(value = "/rest/TournamentRounds/{tournamentResultId}/{roundId}")
	public HttpStatus deleteRound(
			@Parameter(description = "Tournament result id", example = "1", required = true) @PathVariable("tournamentResultId") Long tournamentResultId,
			@Parameter(description = "Round id", example = "1", required = true) @PathVariable("roundId") Integer roundId) {

        log.info("Delete tournament round for result id: {} and round id: {}", tournamentResultId, roundId);
		tournamentService.deleteTournamentRound(tournamentResultId, roundId);

		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Delete round from tournament")
	@DeleteMapping(value = "/rest/TournamentResult/{tournamentResultId}")
	public HttpStatus deleteResult(
			@Parameter(description = "Tournament result id", example = "1", required = true) @PathVariable("tournamentResultId") Long tournamentResultId) {

		log.info("Delete result from tournament: {}", tournamentResultId);
		tournamentService.deleteResult(tournamentResultId);

		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Close tournament. Further updates will not be possible.")
	@PatchMapping(value = "/rest/TournamentClose/{tournamentId}")
	public HttpStatus closeTournament(
			@Parameter(description = "Tournament id to be closed", required = true) @PathVariable("tournamentId") Long tournamentId) {

        log.info("trying to close tournament: {}", tournamentId);

		tournamentService.closeTournament(tournamentId);

		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Delete tournament")
	@DeleteMapping(value = "/rest/Tournament/{tournamentId}")
	public HttpStatus deleteTournament(
			@Parameter(description = "Tournament id to be deleted", example = "1", required = true) @PathVariable("tournamentId") Long tournamentId) {

        log.info("Delete tournament: {}", tournamentId);
		tournamentService.deleteTournament(tournamentId);

		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Add player participant to tournament")
	@PostMapping(value = "/rest/TournamentPlayer")
	public HttpStatus addPlayer(
			@Parameter(description = "TournamentPlayer object", required = true) @RequestBody @Valid TournamentPlayerDto tournamentPlayerDto) {

        log.info("trying to add tournament player: {}", tournamentPlayerDto);

		tournamentService.addPlayer(modelMapper.map(tournamentPlayerDto, TournamentPlayer.class));

		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Delete player participant or all players from tournament")
	@DeleteMapping(value = {"/rest/TournamentPlayer/{tournamentId}/{playerId}", "/rest/TournamentPlayer/{tournamentId}"})
	public HttpStatus deletePlayer(
			@Parameter(description = "Tournament id", example = "1", required = true) @PathVariable("tournamentId") Long tournamentId,
			@Parameter(description = "Player id", example = "1") @PathVariable(name = "playerId", required = false) Long playerId) {

        log.info("Delete tournament player: {} for tournament {}", playerId, tournamentId);

		if (playerId != null) {

			tournamentService.deletePlayer(tournamentId, playerId);
		} else {
			tournamentService.deletePlayers(tournamentId);
		}

		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Return all players belonging to the tournament")
	@GetMapping(value = "/rest/TournamentPlayer/{tournamentId}")
	public List<TournamentPlayer> getTournamentPlayers(
			@Parameter(description = "Tournament id", example = "1", required = true) @PathVariable("tournamentId") Long tournamentId) {
        log.info("Requested player participating in tournament {}", tournamentId);
		return tournamentService.getTournamentPlayers(tournamentId);
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Update player handicap")
	@PatchMapping(value = "/rest/TournamentPlayer")
	public HttpStatus updatePlayer(
			@Parameter(description = "TournamentPlayer object", required = true) @RequestBody @Valid TournamentPlayerDto tournamentPlayerDto) {

        log.info("trying to update tournament player whs: {}", tournamentPlayerDto);

		tournamentService.updatePlayerHcp(tournamentPlayerDto.getTournamentId(), tournamentPlayerDto.getPlayerId(), tournamentPlayerDto.getWhs());

		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Add tee times to tournament")
	@PostMapping(value = "/rest/Tournament/TeeTime/{tournamentId}")
	public HttpStatus addTeeTimes(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@NotNull
			@Positive
			@PathVariable("tournamentId") Long tournamentId,
			@Parameter(description = "TeeTimeParameters object", required = true)
			@RequestBody
			@Valid TeeTimeParametersDto teeTimeParametersDto) {

        log.info("trying to add tee times for tournament: {}", tournamentId);
		tournamentService.addTeeTimes(tournamentId, modelMapper.map(teeTimeParametersDto, TeeTimeParameters.class));
		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Return tee times for tournament")
	@GetMapping(value = "/rest/Tournament/TeeTime/{tournamentId}")
	public ResponseEntity<TeeTimeParametersDto> getTeeTimes(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@PathVariable("tournamentId") @NotNull @Positive Long tournamentId) {

        log.info("Requested tee times for tournament {}", tournamentId);
		var teeTimeParameters = tournamentService.getTeeTimes(tournamentId);
		if (teeTimeParameters == null) {
			return ResponseEntity.noContent().build();
		}

		return ResponseEntity.ok(modelMapper.map(teeTimeParameters, TeeTimeParametersDto.class));
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Delete tee times for tournament")
	@DeleteMapping(value = "/rest/Tournament/TeeTime/{tournamentId}")
	public HttpStatus deleteTeeTimes(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@PathVariable("tournamentId") @NotNull @Positive Long tournamentId) {

        log.info("Delete tee times for tournament {}", tournamentId);
		tournamentService.deleteTeeTimes(tournamentId);
		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Send email notification to subscribers")
	@PostMapping(value = "/rest/Tournament/Notification/{tournamentId}/{sort}")
	public HttpStatus notifySubscribers(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@NotNull
			@Positive
			@Valid
			@PathVariable("tournamentId") Long tournamentId,
			@Parameter(description = "sorting method: 1 - stb net, 2 - stb, 3 - strokes net, 4 - strokes (stroke play); 5 - team strokes net (Texas Scramble)", example = "1", required = true)
			@NotNull
			@Valid
			@Min(1)
			@Max(5)
			@PathVariable("sort") Integer sort) {

        log.info("trying to send notifications for tournament: {} and sort method: {}", tournamentId, sort);
		tournamentService.processNotifications(tournamentId, sort);
		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Add notification to tournament")
	@PostMapping(value = "/rest/Tournament/AddNotification/{tournamentId}")
	public HttpStatus addNotification(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@NotNull
			@Positive
			@PathVariable("tournamentId") Long tournamentId) {

		tournamentService.addNotification(tournamentId);
		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Removes notification from tournament")
	@PostMapping(value = "/rest/Tournament/RemoveNotification/{tournamentId}")
	public HttpStatus removeNotification(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@NotNull
			@Positive
			@PathVariable("tournamentId") Long tournamentId) {

		tournamentService.removeNotification(tournamentId);
		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Return teams of a team tournament (Texas Scramble, Four Ball Stroke Play). Draft teams are returned to the tournament owner only")
	@GetMapping(value = "/rest/Tournament/Teams/{tournamentId}")
	public TournamentTeamsDto getTeams(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@PathVariable("tournamentId") @NotNull @Positive Long tournamentId) {

		log.info("Requested teams for tournament {}", tournamentId);
		var teams = tournamentTeamService.getTeams(tournamentId);
		var teamsDto = new TournamentTeamsDto();
		teamsDto.setFinalized(teams.finalized());
		teamsDto.setTeamSizeMode(teams.teamSizeMode());
		teamsDto.setTeams(mapList(teams.teams(), TournamentTeamDto.class));
		return teamsDto;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Save (replace) the draft teams of a team tournament")
	@PutMapping(value = "/rest/Tournament/Teams/{tournamentId}")
	public HttpStatus saveTeams(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@PathVariable("tournamentId") @NotNull @Positive Long tournamentId,
			@Parameter(description = "Teams", required = true) @RequestBody List<@NotNull @Valid TournamentTeamDto> teams) {

		log.info("trying to save teams for tournament {}", tournamentId);
		tournamentTeamService.saveTeams(tournamentId, teams.stream().map(TournamentController::toTeam).toList());
		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Finalize the teams of a team tournament. It cannot be undone")
	@PostMapping(value = "/rest/Tournament/Teams/{tournamentId}/Finalize")
	public HttpStatus finalizeTeams(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@PathVariable("tournamentId") @NotNull @Positive Long tournamentId) {

		log.info("trying to finalize teams for tournament {}", tournamentId);
		tournamentTeamService.finalizeTeams(tournamentId);
		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Delete the draft teams of a team tournament")
	@DeleteMapping(value = "/rest/Tournament/Teams/{tournamentId}")
	public HttpStatus deleteTeams(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@PathVariable("tournamentId") @NotNull @Positive Long tournamentId) {

		log.info("trying to delete teams for tournament {}", tournamentId);
		tournamentTeamService.deleteTeams(tournamentId);
		return HttpStatus.OK;
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Adds a team round on behalf of the team to a team tournament (Texas Scramble, Four Ball Stroke Play)")
	@PostMapping(value = "/rest/TournamentRoundOnBehalf/Team/{tournamentId}/{teamId}")
	public TournamentRound addTeamRoundOnBehalf(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@PathVariable("tournamentId") @NotNull @Positive Long tournamentId,
			@Parameter(description = "Team id", example = "1", required = true)
			@PathVariable("teamId") @NotNull @Positive Long teamId,
			@Parameter(description = "Team round", required = true) @RequestBody @Valid TeamRoundDto teamRoundDto) {

		log.info("trying to add team round on behalf to tournament: {} and team: {}", tournamentId, teamId);
		return tournamentService.addTeamRoundOnBehalf(tournamentId, teamId, toTeamRoundInput(teamRoundDto));
	}

	@Tag(name = "Tournament API")
	@Operation(summary = "Updates a team round of a team tournament (Texas Scramble, Four Ball Stroke Play) and recalculates the team result")
	@PutMapping(value = "/rest/TournamentRoundOnBehalf/Team/{tournamentId}/{teamId}/{roundId}")
	public TournamentRound updateTeamRoundOnBehalf(
			@Parameter(description = "Tournament id", example = "1", required = true)
			@PathVariable("tournamentId") @NotNull @Positive Long tournamentId,
			@Parameter(description = "Team id", example = "1", required = true)
			@PathVariable("teamId") @NotNull @Positive Long teamId,
			@Parameter(description = "Round id", example = "1", required = true)
			@PathVariable("roundId") @NotNull @Positive Long roundId,
			@Parameter(description = "Team round", required = true) @RequestBody @Valid TeamRoundDto teamRoundDto) {

		log.info("trying to update team round {} on behalf for tournament: {} and team: {}", roundId, tournamentId, teamId);
		return tournamentService.updateTeamRoundOnBehalf(tournamentId, teamId, roundId, toTeamRoundInput(teamRoundDto));
	}

	private static TournamentTeam toTeam(TournamentTeamDto teamDto) {

		var team = new TournamentTeam();
		team.setTeamNumber(teamDto.getTeamNumber());
		teamDto.getPlayers().forEach(playerDto -> {
			var teamPlayer = new TournamentTeamPlayer();
			teamPlayer.setPlayerId(playerDto.getPlayerId());
			team.getPlayers().add(teamPlayer);
		});
		return team;
	}

	private static TeamRoundInput toTeamRoundInput(TeamRoundDto teamRoundDto) {

		var playerTees = new java.util.LinkedHashMap<Long, Long>();
		var playerHoles = new java.util.LinkedHashMap<Long, TeamRoundInput.PlayerHoles>();
		teamRoundDto.getPlayerTees().forEach(playerTee -> {
			playerTees.put(playerTee.getPlayerId(), playerTee.getTeeId());
			playerHoles.put(playerTee.getPlayerId(),
					new TeamRoundInput.PlayerHoles(playerTee.getStrokes(), playerTee.getPats(), playerTee.getPenalties()));
		});
		return new TeamRoundInput(teamRoundDto.getCourseId(), teamRoundDto.getStrokes(), teamRoundDto.getPats(),
				teamRoundDto.getPenalties(), playerTees, playerHoles);
	}
}
