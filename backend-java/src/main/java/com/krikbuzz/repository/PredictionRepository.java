package com.krikbuzz.repository;

import com.krikbuzz.entity.Prediction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PredictionRepository extends JpaRepository<Prediction, Long> {
    List<Prediction> findByMatchIdAndMatchCycleAndInningsAndOverNumberAndStatus(
            String matchId, int matchCycle, int innings, int overNumber, String status);

    List<Prediction> findByMatchIdAndUserIdOrderByCreatedAtDesc(String matchId, Long userId);

    List<Prediction> findByMatchId(String matchId);

    boolean existsByMatchIdAndMatchCycleAndUserIdAndInningsAndOverNumber(
            String matchId, int matchCycle, Long userId, int innings, int overNumber);
}
