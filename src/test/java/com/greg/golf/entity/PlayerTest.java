package com.greg.golf.entity;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.TreeSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlayerTest {

	// like a Hibernate proxy: the id is available only through the getter, the field is not initialized
	private static class ProxyLikePlayer extends Player {

		private final Long proxyId;

		ProxyLikePlayer(Long proxyId) {
			this.proxyId = proxyId;
		}

		@Override
		public Long getId() {
			return proxyId;
		}
	}

	@Test
	@DisplayName("players are compared by the id read through the getter, so a proxy can be added to a sorted set")
	void shouldComparePlayerProxies() {

		var set = new TreeSet<Player>();
		assertDoesNotThrow(() -> set.add(new ProxyLikePlayer(2L)));
		assertDoesNotThrow(() -> set.add(new ProxyLikePlayer(1L)));

		assertEquals(2, set.size());
		assertEquals(1L, set.first().getId());
	}

	@Test
	@DisplayName("players are equal when their ids are equal, also for a proxy")
	void shouldEqualPlayerProxy() {

		var player = new Player();
		player.setId(5L);

		assertTrue(player.equals(new ProxyLikePlayer(5L)));
	}
}
