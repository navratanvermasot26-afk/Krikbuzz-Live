package com.krikbuzz.scoring;

import com.krikbuzz.entity.BallEvent;
import com.krikbuzz.entity.CricketMatch;
import com.krikbuzz.entity.PlayerStat;
import com.krikbuzz.scoring.CricketScoringService.DeliveryOutcome;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CricketScoringServiceTest {

    private final CricketScoringService service = new CricketScoringService();

    private CricketMatch newDemoMatch() {
        CricketMatch m = new CricketMatch();
        m.setId("demo");
        m.setTitle("India vs Australia");
        m.setTeamA("India");
        m.setTeamACode("IND");
        m.setTeamB("Australia");
        m.setTeamBCode("AUS");
        m.setCurrentInnings(1);
        m.setBattingTeamCode("IND");
        m.setBowlingTeamCode("AUS");
        m.setMatchCycle(1);
        m.setStatus("LIVE");
        m.setStrikerName(CricketScoringService.INDIA_XI.get(0).name());
        m.setNonStrikerName(CricketScoringService.INDIA_XI.get(1).name());
        m.setCurrentBowlerName(CricketScoringService.AUSTRALIA_XI.get(8).name());
        return m;
    }

    @Test
    void illegalDeliveriesDoNotAdvanceLegalBallsAndOverEndsAtSixLegalBalls() {
        CricketMatch match = newDemoMatch();
        List<PlayerStat> stats = service.createInitialStatsForInnings("demo", 1, 1);

        long seq = 1;
        // Wide should add 1 run + 1 extra, keep legalBalls = 0
        BallEvent wide = service.applyDelivery(match, stats, new DeliveryOutcome(0, 1, "WIDE", false, false, null), seq++);
        assertFalse(wide.isLegal());
        assertEquals(0, match.getLegalBalls());
        assertEquals(1, match.getRuns());
        assertEquals(1, match.getExtras());
        assertEquals("0.0", wide.getOversDisplay());

        // No-ball with 4 off bat adds 5 runs, keeps legalBalls = 0
        BallEvent nb = service.applyDelivery(match, stats, new DeliveryOutcome(4, 1, "NO_BALL", false, false, null), seq++);
        assertFalse(nb.isLegal());
        assertEquals(0, match.getLegalBalls());
        assertEquals(6, match.getRuns());
        assertEquals(2, match.getExtras());

        // Bowl 6 legal balls
        for (int i = 1; i <= 6; i++) {
            BallEvent b = service.applyDelivery(match, stats, new DeliveryOutcome(1, 0, null, true, false, null), seq++);
            assertTrue(b.isLegal());
            assertEquals(i, b.getBallInOver());
            assertEquals(1, b.getOverNumber());
        }
        assertEquals(6, match.getLegalBalls());
        assertEquals("1.0", CricketScoringService.formatOvers(match.getLegalBalls()));
        assertEquals(12, match.getRuns());
    }

    @Test
    void wicketUpdatesScoreAndBringsNewBatter() {
        CricketMatch match = newDemoMatch();
        List<PlayerStat> stats = service.createInitialStatsForInnings("demo", 1, 1);
        String openingStriker = match.getStrikerName();

        BallEvent wicketBall = service.applyDelivery(match, stats, new DeliveryOutcome(0, 0, null, true, true, "Bowled"), 1L);
        assertTrue(wicketBall.isWicket());
        assertEquals(1, match.getWickets());
        assertNotEquals(openingStriker, match.getStrikerName());
        assertEquals(CricketScoringService.INDIA_XI.get(2).name(), match.getStrikerName());
    }

    @Test
    void inningsTransitionAndMatchResetPreserveSequence() {
        CricketMatch match = newDemoMatch();
        match.setRuns(150);
        match.setWickets(10);
        match.setLegalBalls(95);
        match.setLastSeq(95L);

        boolean moved = service.checkInningsOrMatchCompletion(match);
        assertTrue(moved);
        assertEquals(2, match.getCurrentInnings());
        assertEquals(151, match.getTargetRuns());
        assertEquals("AUS", match.getBattingTeamCode());
        assertEquals(0, match.getRuns());
        assertEquals(95L, match.getLastSeq());

        match.setRuns(152);
        match.setWickets(2);
        service.checkInningsOrMatchCompletion(match);
        assertEquals("COMPLETED", match.getStatus());
        assertTrue(match.getResultText().contains("AUS won by 8 wickets"));

        service.resetMatchForNewCycle(match);
        assertEquals(2, match.getMatchCycle());
        assertEquals(1, match.getCurrentInnings());
        assertEquals("LIVE", match.getStatus());
        assertEquals(95L, match.getLastSeq());
    }
}
