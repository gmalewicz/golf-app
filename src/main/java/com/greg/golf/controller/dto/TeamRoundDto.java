package com.greg.golf.controller.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TeamRoundDto {

	@NotNull
	@Schema(description = "Course identifier", example = "1")
	private Long courseId;

	@NotNull
	@Size(min = 18, max = 18)
	@Schema(description = "Team gross strokes per hole, 16 means the ball has been picked up")
	private List<Integer> strokes;

	@Schema(description = "Team putts per hole, optional")
	private List<Integer> pats;

	@Schema(description = "Team penalties per hole, optional")
	private List<Integer> penalties;

	@NotNull
	@Schema(description = "Tee of each team player")
	private List<@NotNull @Valid TeamRoundPlayerTeeDto> playerTees;
}