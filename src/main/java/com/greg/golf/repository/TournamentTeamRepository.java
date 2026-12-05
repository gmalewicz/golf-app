package com.greg.golf.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.greg.golf.entity.TournamentTeam;

@Repository
public interface TournamentTeamRepository extends JpaRepository<TournamentTeam, Long> {

	@EntityGraph(attributePaths = { "players" })
	List<TournamentTeam> findByTournamentIdOrderByTeamNumberAsc(Long tournamentId);
}