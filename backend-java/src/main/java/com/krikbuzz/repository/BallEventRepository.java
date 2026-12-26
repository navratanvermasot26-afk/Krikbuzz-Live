package com.krikbuzz.repository;

import com.krikbuzz.entity.BallEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BallEventRepository extends JpaRepository<BallEvent, Long> {
    List<BallEvent> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long since);

    List<BallEvent> findTop24ByMatchIdOrderBySeqDesc(String matchId);

    List<BallEvent> findByMatchIdAndMatchCycleAndInningsAndOverNumberOrderBySeqAsc(
            String matchId, int matchCycle, int innings, int overNumber);

    List<BallEvent> findTop12ByMatchIdAndMatchCycleOrderBySeqDesc(String matchId, int matchCycle);

    Optional<BallEvent> findByMatchIdAndSeq(String matchId, long seq);
}
