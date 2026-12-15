package com.mazetrivia.repository;

import com.mazetrivia.entity.MatchResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MatchResultRepository extends JpaRepository<MatchResult, Long> {
    List<MatchResult> findByRoomCodeOrderByJoinedAtAsc(String roomCode);
}
