package com.greg.golf.controller;

import com.greg.golf.service.PzgGatewayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// the paths must not contain "/api", because JwtRequestFilter skips authentication for such paths
@RequiredArgsConstructor
@RestController
public class PzgController {

	private final PzgGatewayService pzgGatewayService;

	@Tag(name = "PZG API")
	@Operation(summary = "Return tournament from Polish Golf Association service.")
	@GetMapping(value = "/rest/PzgTournament/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	public byte[] getTournament(
			@Parameter(description = "PZG tournament id", example = "1", required = true) @PathVariable("id") long id) {

		return pzgGatewayService.getTournament(id);
	}

	@Tag(name = "PZG API")
	@Operation(summary = "Return livescore from Polish Golf Association service.")
	@GetMapping(value = "/rest/PzgLivescore/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	public byte[] getLivescore(
			@Parameter(description = "PZG tournament id", example = "1", required = true) @PathVariable("id") long id,
			@Parameter(description = "stb_netto or sp_brutto", example = "stb_netto", required = true) @RequestParam("format") String format,
			@Parameter(description = "PZG classification id", example = "0", required = true) @RequestParam("classification") long classification) {

		return pzgGatewayService.getLivescore(id, format, classification);
	}

	@Tag(name = "PZG API")
	@Operation(summary = "Return scorecard from Polish Golf Association service.")
	@GetMapping(value = "/rest/PzgScorecard/{playerId}", produces = MediaType.APPLICATION_JSON_VALUE)
	public byte[] getScorecard(
			@Parameter(description = "PZG tournament player id", example = "1", required = true) @PathVariable("playerId") long playerId) {

		return pzgGatewayService.getScorecard(playerId);
	}
}
