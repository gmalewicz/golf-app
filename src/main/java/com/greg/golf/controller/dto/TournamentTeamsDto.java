package com.greg.golf.controller.dto;

import java.util.ArrayList;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TournamentTeamsDto {

	@Schema(description = "Teams have been finalized and are visible to all players")
	private boolean finalized;

	@Schema(description = "Team size mode: 1 - 2 players, 2 - 3 players, 3 - mixed")
	private Integer teamSizeMode;

	@Schema(description = "Teams; empty for players other than the owner until the teams are finalized")
	private List<@Valid TournamentTeamDto> teams = new ArrayList<>();
}