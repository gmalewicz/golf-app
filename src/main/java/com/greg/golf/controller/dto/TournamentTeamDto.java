package com.greg.golf.controller.dto;

import java.util.ArrayList;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TournamentTeamDto {

	@Schema(description = "Team identifier", example = "5")
	private Long id;

	@NotNull
	@Schema(description = "Team number", example = "1")
	private Integer teamNumber;

	@Schema(description = "Team players in the order of the team")
	private List<@Valid TournamentTeamPlayerDto> players = new ArrayList<>();
}