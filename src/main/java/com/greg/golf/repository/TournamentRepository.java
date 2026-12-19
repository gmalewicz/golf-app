package com.greg.golf.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.stereotype.Repository;

import com.greg.golf.entity.Tournament;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

@Repository
public interface TournamentRepository extends JpaRepository<Tournament, Long> {

    List<Tournament>  findAllByOrderByIdDesc(Pageable pageable);

    // locks the tournament row until the end of the transaction, so the changes of the teams and players are serialized
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Tournament t WHERE t.id = :id")
    Optional<Tournament> findByIdForUpdate(@Param("id") Long id);

    // locks the tournament row and reads its current status, a plain entity read could return the state loaded earlier
    @Query(value = "SELECT status FROM tournament WHERE id = :id FOR UPDATE", nativeQuery = true)
    Boolean findStatusForUpdate(@Param("id") Long id);

}
