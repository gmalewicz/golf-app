package com.greg.golf.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.greg.golf.entity.PlayerRound;

@Repository
public interface PlayerRoundRepository extends JpaRepository<PlayerRound, Long> {

	@Transactional(propagation = Propagation.REQUIRED)
	@Modifying
	@Query("UPDATE PlayerRound pr SET pr.whs = :whs, pr.teeId = :teeId, pr.sr = :sr, pr.cr = :cr, pr.teeType = :teeType where pr.playerId = :playerId AND pr.roundId = :roundId")
	void updatePlayerRoundInfo(@Param("whs") Float whs,
							  @Param("sr") Integer sr,
							  @Param("cr") Float cr,
							  @Param("teeId") Long teeId,
							  @Param("teeType") Integer teeType,
							  @Param("playerId") Long playerId,
							  @Param("roundId") Long roundId);

	@Transactional(propagation = Propagation.REQUIRED)
	@Modifying
	@Query("UPDATE PlayerRound pr SET pr.team = :team where pr.playerId = :playerId AND pr.roundId = :roundId")
	void updatePlayerRoundTeam(@Param("team") Integer team,
							  @Param("playerId") Long playerId,
							  @Param("roundId") Long roundId);
	
	
	@Transactional(propagation = Propagation.REQUIRED, readOnly = true)
	@Query("SELECT pr FROM PlayerRound pr WHERE pr.playerId = :playerId AND pr.roundId = :roundId")
	Optional<PlayerRound> getForPlayerAndRound(@Param("playerId") Long playerId, @Param("roundId") Long roundId);
	
	@Transactional(propagation = Propagation.REQUIRED, readOnly = true)
	Optional<List<PlayerRound>> findByRoundIdOrderByPlayerId(Long roundId);

	// locks the player rounds until the end of the transaction, so concurrent requests are processed one by one
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT pr FROM PlayerRound pr WHERE pr.roundId = :roundId ORDER BY pr.playerId")
	List<PlayerRound> findByRoundIdForUpdate(@Param("roundId") Long roundId);

	@Transactional(propagation = Propagation.REQUIRED)
	@Modifying
	@Query("UPDATE PlayerRound pr SET pr.whs = :whs where pr.playerId = :playerId AND pr.roundId = :roundId")
	void updatePlayerRoundWhs(@Param("whs") Float whs,
							  @Param("playerId") Long playerId,
							  @Param("roundId") Long roundId);

	@Transactional(propagation = Propagation.REQUIRED)
	@Modifying
	@Query("UPDATE PlayerRound pr SET pr.tournamentId = null where pr.playerId = :playerId AND pr.tournamentId = :tournamentId")
	void clearTournamentForPlayer(@Param("playerId") Long playerId,
								  @Param("tournamentId") Long tournamentId);

	@Transactional(propagation = Propagation.REQUIRED)
	@Modifying
	@Query("UPDATE PlayerRound pr SET pr.teeId = :teeId, pr.cr = :cr, pr.sr = :sr where pr.playerId = :playerId AND pr.roundId = :roundId")
	void updatePlayerRoundTeeId(@Param("teeId") Long teeId,
								@Param("cr") Float cr,
								@Param("sr") Integer sr,
								@Param("playerId") Long playerId,
								@Param("roundId") Long roundId);


}
