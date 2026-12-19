package com.greg.golf.controller.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TeamRoundPlayerTeeDto {

	@NotNull
	private Long playerId;

	@NotNull
	private Long teeId;

	@Size(min = 18, max = 18)
	@Schema(description = "Gross strokes of the player per hole, 16 means the ball has been picked up, mandatory for Four Ball")
	private List<Integer> strokes;

	@Schema(description = "Putts of the player per hole, optional")
	private List<Integer> pats;

	@Schema(description = "Penalties of the player per hole, optional")
	private List<Integer> penalties;
}