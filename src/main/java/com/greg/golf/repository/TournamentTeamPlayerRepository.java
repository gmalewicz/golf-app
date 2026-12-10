package com.greg.golf.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.greg.golf.entity.TournamentTeamPlayer;

@Repository
public interface TournamentTeamPlayerRepository extends JpaRepository<TournamentTeamPlayer, Long> {

	Optional<TournamentTeamPlayer> findByTournamentIdAndPlayerId(Long tournamentId, Long playerId);
}