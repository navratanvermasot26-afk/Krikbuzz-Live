package com.krikbuzz.repository;

import com.krikbuzz.entity.PlayerStat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlayerStatRepository extends JpaRepository<PlayerStat, Long> {
    List<PlayerStat> findByMatchIdAndMatchCycleAndInningsOrderByBattingOrderAsc(
            String matchId, int matchCycle, int innings);

    List<PlayerStat> findByMatchIdAndMatchCycleOrderByInningsAscBattingOrderAsc(
            String matchId, int matchCycle);

    Optional<PlayerStat> findByMatchIdAndMatchCycleAndInningsAndPlayerName(
            String matchId, int matchCycle, int innings, String playerName);
}
