package com.greg.golf.controller;

import com.greg.golf.controller.dto.*;
import com.greg.golf.entity.*;
import com.greg.golf.entity.helpers.Common;
import com.greg.golf.error.ApiErrorResponse;
import com.greg.golf.error.DeleteTournamentPlayerException;
import com.greg.golf.error.DuplicatePlayerInTournamentException;
import com.greg.golf.error.InvalidTeamsException;
import com.greg.golf.error.RoundNotApplicableForTournamentException;
import com.greg.golf.error.TeamsFinalizedException;
import com.greg.golf.error.TeamsNotFinalizedException;
import com.greg.golf.error.TournamentTypeNotSupportedException;
import com.greg.golf.configuration.MessageSourceConfig;
import com.greg.golf.security.JwtAuthenticationEntryPoint;
import com.greg.golf.security.JwtRequestFilter;
import com.greg.golf.security.oauth.GolfAuthenticationFailureHandler;
import com.greg.golf.security.oauth.GolfAuthenticationSuccessHandler;
import com.greg.golf.security.oauth.GolfOAuth2UserService;
import com.greg.golf.service.TournamentService;
import com.greg.golf.service.UserService;
import com.greg.golf.service.tournament.TournamentTeamService;
import com.greg.golf.util.CacheConfig;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Slf4j
@WebMvcTest(TournamentController.class)
@Import({CacheConfig.class, ApiExceptionHandler.class, MessageSourceConfig.class})
@AutoConfigureMockMvc(addFilters = false)
class TournamentControllerTest {

	@SuppressWarnings("unused")
	@MockitoBean
	private JwtRequestFilter jwtRequestFilter;

	@SuppressWarnings("unused")
	@MockitoBean
	private TournamentService tournamentService;

	@SuppressWarnings("unused")
	@MockitoBean
	private TournamentTeamService tournamentTeamService;

	@SuppressWarnings("unused")
	@MockitoBean
	private ModelMapper modelMapper;

	@SuppressWarnings("unused")
	@MockitoBean
	private PasswordEncoder bCryptPasswordEncoder;

	@SuppressWarnings("unused")
	@MockitoBean
	private JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

	@SuppressWarnings("unused")
	@MockitoBean
	private UserService userService;

	@SuppressWarnings("unused")
	@MockitoBean
	private GolfOAuth2UserService golfOAuth2UserService;

	@SuppressWarnings("unused")
	@MockitoBean
	private GolfAuthenticationSuccessHandler golfAuthenticationSuccessHandler;

	@SuppressWarnings("unused")
	@MockitoBean
	private GolfAuthenticationFailureHandler golfAuthenticationFailureHandler;

	@SuppressWarnings("unused")
	@Autowired
	private MockMvc mockMvc;

	private final JsonMapper objectMapper = JsonMapper.builder().build();

	@DisplayName("Should get all tournaments with correct result")
	@Test
	void getTournamentsAndReturn200() throws Exception {

		var outputLst = new ArrayList<Tournament>();

		when(tournamentService.findAllTournamentsPageable(any())).thenReturn(outputLst);
		mockMvc.perform(get("/rest/Tournament/1")).andExpect(status().isOk());

	}

	@DisplayName("Should get tournament results with correct result")
	@Test
	void getTournamentResultsTest() throws Exception {

		var outputLst = new ArrayList<TournamentResult>();

		when(tournamentService.findAllTournamentsResults(1L)).thenReturn(outputLst);
		mockMvc.perform(get("/rest/TournamentResult/1")).andExpect(status().isOk());
	}

	@DisplayName("Should get applicable rounds for tournament with correct result")
	@Test
	void getRoundsForTournamentTest() throws Exception {

		var outputLst = new ArrayList<Round>();

		when(tournamentService.getAllPossibleRoundsForTournament(1L)).thenReturn(outputLst);
		mockMvc.perform(get("/rest/TournamentRounds/1")).andExpect(status().isOk());
	}

	@DisplayName("Should add round to tournament with correct result")
	@Test
	void addRoundToTournamentWhenValidInputThenReturns200() throws Exception {

		var input = new LimitedRoundDto();
		input.setId(1L);

		when(modelMapper.map(any(), any())).thenReturn(null);

		mockMvc.perform(post("/rest/TournamentRound/1/1").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should add tournament with correct result")
	@Test
	void addTournamentWhenValidInputThenReturns200() throws Exception {

		var input = new TournamentDto();
		input.setId(1L);
		input.setName("Test");
		input.setStartDate(Instant.ofEpochMilli(1));
		input.setEndDate(Instant.ofEpochMilli(1));
		input.setBestRounds(0);

		when(modelMapper.map(any(), any())).thenReturn(null);

		mockMvc.perform(post("/rest/Tournament").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should accept Four Ball Stroke Play and reject unknown tournament type")
	@Test
	void addTournamentTypeBoundsTest() throws Exception {

		var input = new TournamentDto();
		input.setId(1L);
		input.setName("Test");
		input.setStartDate(Instant.ofEpochMilli(1));
		input.setEndDate(Instant.ofEpochMilli(1));
		input.setBestRounds(0);
		input.setType(2);
		input.setPlayHcpMultiplayer(0.85f);

		when(modelMapper.map(any(), any())).thenReturn(null);

		mockMvc.perform(post("/rest/Tournament").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isOk());

		input.setType(3);
		mockMvc.perform(post("/rest/Tournament").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isBadRequest());
	}

	@DisplayName("Should get rounds added for tournament with correct result")
	@Test
	void getAddedRoundsForTournamentTest() throws Exception {

		var outputLst = new ArrayList<TournamentRound>();

		when(tournamentService.getTournamentRoundsForResult(1L)).thenReturn(outputLst);
		mockMvc.perform(get("/rest/TournamentResultRound/1")).andExpect(status().isOk());
	}

	@DisplayName("Should add round for tournament on behalf with correct result")
	@Test
	void addRoundOnBehalfWhenValidInputThenReturns200() throws Exception {

		var input = new RoundDto();
		input.setId(1L);
		input.setFormat(Common.STROKE_PLAY_FORMAT);

		var outputLst = new TournamentRound();

		when(tournamentService.addRoundOnBehalf(any(), any())).thenReturn(outputLst);


		when(modelMapper.map(any(), any())).thenReturn(null);

		mockMvc.perform(post("/rest/TournamentRoundOnBehalf/1").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should delete result from tournament")
	@Test
	void deleteResultFromTournamentWhenValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).deleteResult(anyLong());
		mockMvc.perform(delete("/rest/TournamentResult/1")).andExpect(status().isOk());
	}

	@DisplayName("Should delete player round from tournament")
	@Test
	void deletePlayerRoundFromTournamentWhenValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).deleteTournamentRound(anyLong(), anyInt());
		mockMvc.perform(delete("/rest/TournamentRounds/1/1")).andExpect(status().isOk());
	}


	@DisplayName("Should close tournament with correct result")
	@Test
	void closeTournamentWithValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).closeTournament(any());

		mockMvc.perform(patch("/rest/TournamentClose/1")).andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should delete tournament")
	@Test
	void deleteTournamentWhenValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).deleteTournament(anyLong());
		mockMvc.perform(delete("/rest/Tournament/1")).andExpect(status().isOk());
	}

	@DisplayName("Should add player participant to tournament")
	@Test
	void addTournamentPlayerWhenValidInputThenReturns200() throws Exception {

		var input = new TournamentPlayerDto();
		input.setPlayerId(1L);
		input.setTournamentId(1L);

		doNothing().when(tournamentService).addPlayer(any());

		mockMvc.perform(post("/rest/TournamentPlayer").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should delete tournament single player")
	@Test
	void deleteTournamentPlayerWhenValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).deletePlayer(anyLong(), anyLong());
		mockMvc.perform(delete("/rest/TournamentPlayer/1/1")).andExpect(status().isOk());
	}

	@DisplayName("Should delete tournament all player")
	@Test
	void deleteTournamentAllPlayersWhenValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).deletePlayers(anyLong());
		mockMvc.perform(delete("/rest/TournamentPlayer/1")).andExpect(status().isOk());
	}

	@DisplayName("Should get all players belonging to tournament with correct result")
	@Test
	void getAllTournamentPlayersTest() throws Exception {

		var outputLst = new ArrayList<TournamentPlayer>();

		when(tournamentService.getTournamentPlayers(any())).thenReturn(outputLst);
		mockMvc.perform(get("/rest/TournamentPlayer/1")).andExpect(status().isOk());
	}

	@DisplayName("Delete player with results")
	@Test
	void deletePlayer_withResults_thenReturns405() throws Exception {

		doThrow(new DeleteTournamentPlayerException()).when(tournamentService).deletePlayers(1L);
		MvcResult mvcResult = mockMvc.perform(delete("/rest/TournamentPlayer/1")).andExpect(status().isMethodNotAllowed()).andReturn();

		String actualResponseBody = mvcResult.getResponse().getContentAsString();

		assertThat(actualResponseBody)
				.isEqualToIgnoringWhitespace(objectMapper.writeValueAsString(new ApiErrorResponse("19", "Unable to delete player from tournament. Remove results first.")));
	}

	@DisplayName("Attempt to add the player twice")
	@Test
	void addPlayerTwice_thenReturns405() throws Exception {

		var input = new TournamentPlayerDto();
		input.setPlayerId(1L);
		input.setTournamentId(1L);

		doThrow(new DuplicatePlayerInTournamentException()).when(tournamentService).addPlayer(any());
		MvcResult mvcResult = mockMvc.perform(post("/rest/TournamentPlayer").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isMethodNotAllowed()).andReturn();

		String actualResponseBody = mvcResult.getResponse().getContentAsString();

		assertThat(actualResponseBody)
				.isEqualToIgnoringWhitespace(objectMapper.writeValueAsString(new ApiErrorResponse("20", "Player already added to the tournament.")));
	}

	@DisplayName("Should update player handicap")
	@Test
	void updateTournamentPlayerWhenValidInputThenReturns200() throws Exception {

		var input = new TournamentPlayerDto();
		input.setPlayerId(1L);
		input.setTournamentId(1L);
		input.setWhs(1F);

		doNothing().when(tournamentService).updatePlayerHcp(anyLong(), anyLong(), anyFloat());
		mockMvc.perform(patch("/rest/TournamentPlayer").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should add tee time for tournament")
	@Test
	void addTeeTimesWhenValidInputThenReturns200() throws Exception {

		var teeTimeParametersDto = new TeeTimeParametersDto();
		teeTimeParametersDto.setFirstTeeTime("10:00");
		teeTimeParametersDto.setTeeTimes(new ArrayList<>());
		teeTimeParametersDto.setFlightSize(4);
		teeTimeParametersDto.setPublished(false);
		teeTimeParametersDto.setTeeTimeStep(10);

		doNothing().when(tournamentService).addTeeTimes(any(), any());

		mockMvc.perform(post("/rest/Tournament/TeeTime/1").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(teeTimeParametersDto))).andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should get tee times belonging to tournament with correct result")
	@Test
	void getTeeTimeTest() throws Exception {

		var output = new TeeTimeParameters();

		when(tournamentService.getTeeTimes(any())).thenReturn(output);
		mockMvc.perform(get("/rest/Tournament/TeeTime/1")).andExpect(status().isOk());
	}

	@DisplayName("Should delete tee time")
	@Test
	void deleteTeeTimesWhenValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).deleteTeeTimes(anyLong());
		mockMvc.perform(delete("/rest/Tournament/TeeTime/1")).andExpect(status().isOk());
	}

	@DisplayName("Should process notification")
	@Test
	void processNotificationWhenValidInputThenReturns200() throws Exception {

		when(tournamentService.processNotifications(any(), any())).thenReturn(0);

		mockMvc.perform(post("/rest/Tournament/Notification/1/1").contentType("application/json"))
				.andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should add notification")
	@Test
	void addNotificationWhenValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).addNotification(any());

		mockMvc.perform(post("/rest/Tournament/AddNotification/1").contentType("application/json"))
				.andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should remove notification")
	@Test
	void removeNotificationWhenValidInputThenReturns200() throws Exception {

		doNothing().when(tournamentService).removeNotification(any());

		mockMvc.perform(post("/rest/Tournament/RemoveNotification/1").contentType("application/json"))
				.andExpect(status().isOk()).andReturn();
	}

	@DisplayName("Should accept the team strokes net notification sort and reject an unknown sort")
	@Test
	void processNotificationTeamSortTest() throws Exception {

		when(tournamentService.processNotifications(any(), any())).thenReturn(0);

		mockMvc.perform(post("/rest/Tournament/Notification/1/5").contentType("application/json"))
				.andExpect(status().isOk());
		mockMvc.perform(post("/rest/Tournament/Notification/1/6").contentType("application/json"))
				.andExpect(status().isBadRequest());
	}

	@DisplayName("Should return teams with the finalization status")
	@Test
	void getTeamsTest() throws Exception {

		when(tournamentTeamService.getTeams(1L))
				.thenReturn(new TournamentTeamService.TournamentTeams(true, 1, new ArrayList<>()));

		MvcResult mvcResult = mockMvc.perform(get("/rest/Tournament/Teams/1")).andExpect(status().isOk()).andReturn();

		var teams = objectMapper.readValue(mvcResult.getResponse().getContentAsString(), TournamentTeamsDto.class);
		assertThat(teams.isFinalized()).isTrue();
		assertThat(teams.getTeamSizeMode()).isEqualTo(1);
	}

	@DisplayName("Should save teams")
	@Test
	void saveTeamsTest() throws Exception {

		var player = new TournamentTeamPlayerDto();
		player.setPlayerId(1L);
		var team = new TournamentTeamDto();
		team.setTeamNumber(1);
		team.getPlayers().add(player);

		mockMvc.perform(put("/rest/Tournament/Teams/1").contentType("application/json")
				.content(objectMapper.writeValueAsString(java.util.List.of(team)))).andExpect(status().isOk());

		verify(tournamentTeamService).saveTeams(eq(1L), argThat(teams -> teams.size() == 1
				&& teams.getFirst().getTeamNumber() == 1
				&& teams.getFirst().getPlayers().getFirst().getPlayerId() == 1L));
	}

	@DisplayName("Should accept PUT requests from the allowed origin")
	@Test
	void putFromAllowedOriginTest(@Value("${cors.allowedOrigins}") String allowedOrigin) throws Exception {

		mockMvc.perform(put("/rest/Tournament/Teams/1").header("Origin", "https://" + allowedOrigin)
				.contentType("application/json").content("[]")).andExpect(status().isOk());
	}

	@DisplayName("Should reject saving teams with null players")
	@Test
	void saveTeamsWithNullPlayersTest() throws Exception {

		mockMvc.perform(put("/rest/Tournament/Teams/1").contentType("application/json")
				.content("[{\"teamNumber\":1,\"players\":null}]")).andExpect(status().isBadRequest());
		mockMvc.perform(put("/rest/Tournament/Teams/1").contentType("application/json")
				.content("[{\"teamNumber\":1,\"players\":[null]}]")).andExpect(status().isBadRequest());
		mockMvc.perform(put("/rest/Tournament/Teams/1").contentType("application/json")
				.content("[null]")).andExpect(status().isBadRequest());

		verify(tournamentTeamService, never()).saveTeams(any(), any());
	}

	@DisplayName("Should reject saving teams when they are finalized")
	@Test
	void saveTeamsWhenFinalizedTest() throws Exception {

		doThrow(new TeamsFinalizedException()).when(tournamentTeamService).saveTeams(any(), any());

		mockMvc.perform(put("/rest/Tournament/Teams/1").contentType("application/json").content("[]"))
				.andExpect(status().isConflict());
	}

	@DisplayName("Should finalize teams")
	@Test
	void finalizeTeamsTest() throws Exception {

		mockMvc.perform(post("/rest/Tournament/Teams/1/Finalize")).andExpect(status().isOk());
		verify(tournamentTeamService).finalizeTeams(1L);
	}

	@DisplayName("Should reject finalization of invalid teams")
	@Test
	void finalizeInvalidTeamsTest() throws Exception {

		doThrow(new InvalidTeamsException("no team has been defined")).when(tournamentTeamService).finalizeTeams(any());

		MvcResult mvcResult = mockMvc.perform(post("/rest/Tournament/Teams/1/Finalize"))
				.andExpect(status().isBadRequest()).andReturn();

		assertThat(mvcResult.getResponse().getContentAsString())
				.isEqualToIgnoringWhitespace(objectMapper.writeValueAsString(new ApiErrorResponse("34", "Invalid teams")));
	}

	@DisplayName("Should delete teams")
	@Test
	void deleteTeamsTest() throws Exception {

		mockMvc.perform(delete("/rest/Tournament/Teams/1")).andExpect(status().isOk());
		verify(tournamentTeamService).deleteTeams(1L);
	}

	@DisplayName("Should reject teams for a stroke play tournament")
	@Test
	void getTeamsForStrokePlayTest() throws Exception {

		when(tournamentTeamService.getTeams(1L)).thenThrow(new TournamentTypeNotSupportedException());

		mockMvc.perform(get("/rest/Tournament/Teams/1")).andExpect(status().isBadRequest());
	}

	@DisplayName("Should add and update a team round on behalf")
	@Test
	void teamRoundOnBehalfTest() throws Exception {

		var playerTee = new TeamRoundPlayerTeeDto();
		playerTee.setPlayerId(1L);
		playerTee.setTeeId(2L);
		var teamRound = new TeamRoundDto();
		teamRound.setCourseId(1L);
		teamRound.setStrokes(java.util.Collections.nCopies(18, 4));
		teamRound.setPlayerTees(java.util.List.of(playerTee));

		when(tournamentService.addTeamRoundOnBehalf(eq(1L), eq(3L), any())).thenReturn(new TournamentRound());
		when(tournamentService.updateTeamRoundOnBehalf(eq(1L), eq(3L), eq(5L), any())).thenReturn(new TournamentRound());

		mockMvc.perform(post("/rest/TournamentRoundOnBehalf/Team/1/3").contentType("application/json")
				.content(objectMapper.writeValueAsString(teamRound))).andExpect(status().isOk());
		mockMvc.perform(put("/rest/TournamentRoundOnBehalf/Team/1/3/5").contentType("application/json")
				.content(objectMapper.writeValueAsString(teamRound))).andExpect(status().isOk());

		verify(tournamentService).addTeamRoundOnBehalf(eq(1L), eq(3L),
				argThat(input -> input.strokes().size() == 18 && input.playerTees().get(1L) == 2L));
	}

	@DisplayName("Should reject a team round without 18 strokes")
	@Test
	void teamRoundOnBehalfInvalidTest() throws Exception {

		var teamRound = new TeamRoundDto();
		teamRound.setCourseId(1L);
		teamRound.setStrokes(java.util.List.of(4, 4));
		teamRound.setPlayerTees(new ArrayList<>());

		mockMvc.perform(post("/rest/TournamentRoundOnBehalf/Team/1/3").contentType("application/json")
				.content(objectMapper.writeValueAsString(teamRound))).andExpect(status().isBadRequest());
	}

	@DisplayName("Should return the reason when the round is not applicable")
	@Test
	void roundNotApplicableTest() throws Exception {

		var limitedRoundDto = new LimitedRoundDto();
		limitedRoundDto.setId(1L);
		when(tournamentService.addRound(any(), any(), any(), anyBoolean()))
				.thenThrow(new RoundNotApplicableForTournamentException("the round is not a Texas Scramble round"));

		MvcResult mvcResult = mockMvc.perform(post("/rest/TournamentRound/1/1").contentType("application/json")
				.content(objectMapper.writeValueAsString(limitedRoundDto))).andExpect(status().isBadRequest()).andReturn();

		assertThat(mvcResult.getResponse().getContentAsString())
				.isEqualToIgnoringWhitespace(objectMapper.writeValueAsString(new ApiErrorResponse("36",
						"The round cannot be added to the tournament")));
	}

	@DisplayName("Should reject closing when the teams are not finalized")
	@Test
	void closeWhenTeamsNotFinalizedTest() throws Exception {

		doThrow(new TeamsNotFinalizedException()).when(tournamentService).closeTournament(any());

		mockMvc.perform(patch("/rest/TournamentClose/1")).andExpect(status().isConflict());
	}
}
