package com.greg.golf.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TournamentTeamPlayerDto {

	@NotNull
	@Schema(description = "Player identifier", example = "25")
	private Long playerId;

	@Schema(description = "Player nick", example = "golfer")
	private String nick;
}