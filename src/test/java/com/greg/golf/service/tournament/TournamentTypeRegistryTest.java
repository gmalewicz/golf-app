package com.greg.golf.service.tournament;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.greg.golf.entity.Tournament;
import com.greg.golf.error.InvalidTeamsException;
import com.greg.golf.error.TournamentTypeNotSupportedException;

class TournamentTypeRegistryTest {

	@DisplayName("Should resolve the handler by the tournament type, a missing type means stroke play")
	@Test
	void resolveHandlerTest() {

		var strokePlay = mock(TournamentTypeHandler.class);
		when(strokePlay.type()).thenReturn(TournamentType.STROKE_PLAY);
		var texas = mock(TournamentTypeHandler.class);
		when(texas.type()).thenReturn(TournamentType.TEXAS_SCRAMBLE);

		var registry = new TournamentTypeRegistry(List.of(strokePlay, texas));

		var tournament = new Tournament();
		tournament.setType(1);
		assertSame(texas, registry.get(tournament));
		tournament.setType(0);
		assertSame(strokePlay, registry.get(tournament));
		tournament.setType(null);
		assertSame(strokePlay, registry.get(tournament));
	}

	@DisplayName("Should resolve the Four Ball Stroke Play handler by the type code 2")
	@Test
	void resolveFourBallTest() {

		var texas = mock(TournamentTypeHandler.class);
		when(texas.type()).thenReturn(TournamentType.TEXAS_SCRAMBLE);
		var fourBall = mock(TournamentTypeHandler.class);
		when(fourBall.type()).thenReturn(TournamentType.FOUR_BALL_STROKE_PLAY);
		var registry = new TournamentTypeRegistry(List.of(texas, fourBall));

		var tournament = new Tournament();
		tournament.setType(2);
		assertSame(fourBall, registry.get(tournament));
		assertSame(fourBall, registry.get(TournamentType.fromCode(2)));
		assertEquals(TournamentType.FOUR_BALL_STROKE_PLAY, TournamentType.fromCode(2));
		tournament.setType(1);
		assertSame(texas, registry.get(tournament));
	}

	@DisplayName("Should throw for an unknown type or a type without a handler")
	@Test
	void unknownTypeTest() {

		var strokePlay = mock(TournamentTypeHandler.class);
		when(strokePlay.type()).thenReturn(TournamentType.STROKE_PLAY);
		var registry = new TournamentTypeRegistry(List.of(strokePlay));

		var tournament = new Tournament();
		tournament.setType(7);
		assertThrows(TournamentTypeNotSupportedException.class, () -> registry.get(tournament));
		assertThrows(TournamentTypeNotSupportedException.class, () -> registry.get(TournamentType.TEXAS_SCRAMBLE));
	}

	@DisplayName("Should apply the Texas Scramble allowances from the lowest to the highest handicap")
	@Test
	void allowancesTest() {

		// the same allowances as TEXAS_SCRAMBLE_ALLOWANCES in texas-scramble.routines.ts
		assertArrayEquals(new int[] {15, 35}, TexasScrambleAllowances.allowances(List.of(20.0, 10.0)));
		assertArrayEquals(new int[] {35, 15}, TexasScrambleAllowances.allowances(List.of(10.0, 10.0)));
		assertArrayEquals(new int[] {20, 10, 30}, TexasScrambleAllowances.allowances(List.of(12.0, 30.0, 5.0)));
		assertEquals(7, TexasScrambleAllowances.teamHandicap(List.of(10.0, 20.0)));
		assertEquals(6, TexasScrambleAllowances.teamHandicap(List.of(5.0, 10.0, 20.0)));
		var single = List.of(1.0);
		assertThrows(IllegalArgumentException.class, () -> TexasScrambleAllowances.allowances(single));
	}

	@DisplayName("Should resolve the team size mode")
	@Test
	void teamSizeModeTest() {

		assertThat(TeamSizeMode.fromCode(1).getAllowedSizes()).containsExactly(2);
		assertThat(TeamSizeMode.fromCode(2).getAllowedSizes()).containsExactly(3);
		assertThat(TeamSizeMode.fromCode(3).getAllowedSizes()).containsExactlyInAnyOrder(2, 3);
		assertEquals(3, TeamSizeMode.MIXED.maxSize());
		assertThrows(InvalidTeamsException.class, () -> TeamSizeMode.fromCode(null));
		assertThrows(InvalidTeamsException.class, () -> TeamSizeMode.fromCode(4));
	}
}
