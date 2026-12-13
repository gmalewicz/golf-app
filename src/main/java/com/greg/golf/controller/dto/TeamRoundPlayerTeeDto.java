package com.greg.golf.controller.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TeamRoundPlayerTeeDto {

	@NotNull
	private Long playerId;

	@NotNull
	private Long teeId;
}