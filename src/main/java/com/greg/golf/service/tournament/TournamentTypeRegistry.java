package com.greg.golf.service.tournament;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.greg.golf.entity.Tournament;
import com.greg.golf.error.TournamentTypeNotSupportedException;

@Component
public class TournamentTypeRegistry {

	private final Map<TournamentType, TournamentTypeHandler> handlers = new EnumMap<>(TournamentType.class);

	public TournamentTypeRegistry(List<TournamentTypeHandler> typeHandlers) {
		typeHandlers.forEach(handler -> handlers.put(handler.type(), handler));
	}

	public TournamentTypeHandler get(TournamentType type) {
		var handler = handlers.get(type);
		if (handler == null) {
			throw new TournamentTypeNotSupportedException();
		}
		return handler;
	}

	public TournamentTypeHandler get(Tournament tournament) {
		return get(TournamentType.fromCode(tournament.getType()));
	}
}