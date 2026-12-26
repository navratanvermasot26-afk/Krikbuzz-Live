package com.krikbuzz.scoring;

import com.krikbuzz.dto.MatchDtos.*;
import com.krikbuzz.entity.BallEvent;
import com.krikbuzz.entity.CricketMatch;
import com.krikbuzz.entity.PlayerStat;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class CricketScoringService {

    public static final int MAX_OVERS = 20;
    public static final int MAX_WICKETS = 10;

    public record DeliveryOutcome(
            int runsOffBat,
            int extras,
            String extraType, // null, "WIDE", "NO_BALL"
            boolean legal,
            boolean wicket,
            String wicketType // null, "Bowled", "Caught", "LBW", "Run Out", "Stumped"
    ) {
        public int totalRuns() {
            return runsOffBat + extras;
        }
    }

    public record PlayerTemplate(String name, String role) {}

    public static final List<PlayerTemplate> INDIA_XI = List.of(
            new PlayerTemplate("Rohit Sharma", "BATTER"),
            new PlayerTemplate("Yashasvi Jaiswal", "BATTER"),
            new PlayerTemplate("Virat Kohli", "BATTER"),
            new PlayerTemplate("Suryakumar Yadav", "BATTER"),
            new PlayerTemplate("Rishabh Pant", "BATTER"),
            new PlayerTemplate("Hardik Pandya", "ALLROUNDER"),
            new PlayerTemplate("Ravindra Jadeja", "ALLROUNDER"),
            new PlayerTemplate("Axar Patel", "ALLROUNDER"),
            new PlayerTemplate("Kuldeep Yadav", "BOWLER"),
            new PlayerTemplate("Jasprit Bumrah", "BOWLER"),
            new PlayerTemplate("Arshdeep Singh", "BOWLER")
    );

    public static final List<PlayerTemplate> AUSTRALIA_XI = List.of(
            new PlayerTemplate("Travis Head", "BATTER"),
            new PlayerTemplate("Mitchell Marsh", "ALLROUNDER"),
            new PlayerTemplate("Steven Smith", "BATTER"),
            new PlayerTemplate("Glenn Maxwell", "ALLROUNDER"),
            new PlayerTemplate("Marcus Stoinis", "ALLROUNDER"),
            new PlayerTemplate("Josh Inglis", "BATTER"),
            new PlayerTemplate("Tim David", "BATTER"),
            new PlayerTemplate("Pat Cummins", "BOWLER"),
            new PlayerTemplate("Mitchell Starc", "BOWLER"),
            new PlayerTemplate("Adam Zampa", "BOWLER"),
            new PlayerTemplate("Josh Hazlewood", "BOWLER")
    );

    public List<PlayerStat> createInitialStatsForInnings(String matchId, int cycle, int innings) {
        String battingCode = innings == 1 ? "IND" : "AUS";
        String bowlingCode = innings == 1 ? "AUS" : "IND";
        List<PlayerTemplate> battingSquad = innings == 1 ? INDIA_XI : AUSTRALIA_XI;
        List<PlayerTemplate> bowlingSquad = innings == 1 ? AUSTRALIA_XI : INDIA_XI;

        List<PlayerStat> stats = new ArrayList<>();
        for (int i = 0; i < battingSquad.size(); i++) {
            PlayerTemplate p = battingSquad.get(i);
            PlayerStat ps = new PlayerStat();
            ps.setMatchId(matchId);
            ps.setMatchCycle(cycle);
            ps.setInnings(innings);
            ps.setPlayerName(p.name());
            ps.setTeamCode(battingCode);
            ps.setPlayerRole(p.role());
            ps.setBattingOrder(i + 1);
            stats.add(ps);
        }
        for (int i = 0; i < bowlingSquad.size(); i++) {
            PlayerTemplate p = bowlingSquad.get(i);
            PlayerStat ps = new PlayerStat();
            ps.setMatchId(matchId);
            ps.setMatchCycle(cycle);
            ps.setInnings(innings);
            ps.setPlayerName(p.name());
            ps.setTeamCode(bowlingCode);
            ps.setPlayerRole(p.role());
            ps.setBattingOrder(100 + i + 1);
            stats.add(ps);
        }
        return stats;
    }

    public BallEvent applyDelivery(
            CricketMatch match,
            List<PlayerStat> inningsStats,
            DeliveryOutcome outcome,
            long nextSeq) {

        String battingTeam = match.getBattingTeamCode();
        String bowlingTeam = match.getBowlingTeamCode();

        PlayerStat striker = findPlayer(inningsStats, match.getStrikerName(), battingTeam);
        PlayerStat nonStriker = findPlayer(inningsStats, match.getNonStrikerName(), battingTeam);
        PlayerStat bowler = findPlayer(inningsStats, match.getCurrentBowlerName(), bowlingTeam);

        int prevLegalBalls = match.getLegalBalls();
        int overNumber = (prevLegalBalls / 6) + 1;
        int ballInOver = (prevLegalBalls % 6) + 1;

        int newLegalBalls = outcome.legal() ? prevLegalBalls + 1 : prevLegalBalls;
        int totalRuns = outcome.totalRuns();

        match.setRuns(match.getRuns() + totalRuns);
        match.setExtras(match.getExtras() + outcome.extras());
        match.setLegalBalls(newLegalBalls);
        match.setLastSeq(nextSeq);
        match.setUpdatedAt(Instant.now());

        // Batter stats
        if (!"WIDE".equals(outcome.extraType())) {
            striker.setBallsFaced(striker.getBallsFaced() + 1);
            striker.setRuns(striker.getRuns() + outcome.runsOffBat());
            if (outcome.runsOffBat() == 4) striker.setFours(striker.getFours() + 1);
            if (outcome.runsOffBat() == 6) striker.setSixes(striker.getSixes() + 1);
        }

        // Bowler stats
        bowler.setRunsConceded(bowler.getRunsConceded() + totalRuns);
        if (outcome.legal()) {
            bowler.setBowlingBalls(bowler.getBowlingBalls() + 1);
        }

        String dismissedBatterName = null;
        if (outcome.wicket()) {
            match.setWickets(match.getWickets() + 1);
            striker.setOut(true);
            String wType = outcome.wicketType() != null ? outcome.wicketType() : "Caught";
            striker.setDismissalText(wType + " b " + bowler.getPlayerName());
            dismissedBatterName = striker.getPlayerName();
            if (!"Run Out".equalsIgnoreCase(wType)) {
                bowler.setWicketsTaken(bowler.getWicketsTaken() + 1);
            }
        }

        String oversDisplay = formatOvers(newLegalBalls);
        double runRate = calculateRunRate(match.getRuns(), newLegalBalls);

        BallEvent ball = new BallEvent();
        ball.setMatchId(match.getId());
        ball.setSeq(nextSeq);
        ball.setMatchCycle(match.getMatchCycle());
        ball.setInnings(match.getCurrentInnings());
        ball.setOverNumber(overNumber);
        ball.setBallInOver(ballInOver);
        ball.setLegalBallNumber(newLegalBalls);
        ball.setBatter(striker.getPlayerName());
        ball.setNonStriker(nonStriker.getPlayerName());
        ball.setBowler(bowler.getPlayerName());
        ball.setRuns(totalRuns);
        ball.setRunsOffBat(outcome.runsOffBat());
        ball.setExtras(outcome.extras());
        ball.setExtraType(outcome.extraType());
        ball.setLegal(outcome.legal());
        ball.setWicket(outcome.wicket());
        ball.setWicketType(outcome.wicketType());
        ball.setDismissedBatter(dismissedBatterName);
        ball.setBattingTeam(battingTeam);
        ball.setBowlingTeam(bowlingTeam);
        ball.setTeamRuns(match.getRuns());
        ball.setTeamWickets(match.getWickets());
        ball.setOversDisplay(oversDisplay);
        ball.setRunRate(runRate);
        ball.setCreatedAt(Instant.now());

        // Bring in next batter if wicket fell and team not all out
        if (outcome.wicket() && match.getWickets() < MAX_WICKETS) {
            PlayerStat nextBatter = inningsStats.stream()
                    .filter(p -> p.getTeamCode().equals(battingTeam))
                    .filter(p -> !p.isOut())
                    .filter(p -> !p.getPlayerName().equals(nonStriker.getPlayerName()))
                    .filter(p -> !p.getPlayerName().equals(striker.getPlayerName()))
                    .min(Comparator.comparingInt(PlayerStat::getBattingOrder))
                    .orElse(null);
            if (nextBatter != null) {
                match.setStrikerName(nextBatter.getPlayerName());
            }
        }

        // Rotate strike on odd runs (when no wicket, or even if run out non-striker assumed striker replaced)
        if (!outcome.wicket() && (outcome.runsOffBat() % 2 == 1 || ("WIDE".equals(outcome.extraType()) && (outcome.extras() - 1) % 2 == 1))) {
            swapStrike(match);
        }

        // End of over rotation & bowler change
        if (outcome.legal() && newLegalBalls > 0 && newLegalBalls % 6 == 0) {
            swapStrike(match);
            if (newLegalBalls < MAX_OVERS * 6 && match.getWickets() < MAX_WICKETS) {
                String nextBowler = selectNextBowler(inningsStats, bowlingTeam, bowler.getPlayerName(), overNumber);
                match.setCurrentBowlerName(nextBowler);
            }
        }

        return ball;
    }

    public boolean checkInningsOrMatchCompletion(CricketMatch match) {
        boolean allOut = match.getWickets() >= MAX_WICKETS;
        boolean oversComplete = match.getLegalBalls() >= MAX_OVERS * 6;

        if (match.getCurrentInnings() == 1) {
            if (allOut || oversComplete) {
                match.setInnings1Runs(match.getRuns());
                match.setInnings1Wickets(match.getWickets());
                match.setInnings1Balls(match.getLegalBalls());
                match.setTargetRuns(match.getRuns() + 1);
                // Transition immediately to Innings 2
                match.setCurrentInnings(2);
                match.setBattingTeamCode(match.getTeamBCode());
                match.setBowlingTeamCode(match.getTeamACode());
                match.setRuns(0);
                match.setWickets(0);
                match.setLegalBalls(0);
                match.setExtras(0);
                match.setStrikerName(AUSTRALIA_XI.get(0).name());
                match.setNonStrikerName(AUSTRALIA_XI.get(1).name());
                match.setCurrentBowlerName(INDIA_XI.get(9).name()); // Jasprit Bumrah opens
                match.setStatus("LIVE");
                match.setResultText(match.getTeamACode() + " posted " + match.getInnings1Runs()
                        + "/" + match.getInnings1Wickets() + ". Target: " + match.getTargetRuns());
                return true;
            }
            return false;
        } else {
            int target = match.getTargetRuns() != null ? match.getTargetRuns() : 160;
            if (match.getRuns() >= target) {
                int wicketsLeft = MAX_WICKETS - match.getWickets();
                match.setStatus("COMPLETED");
                match.setResultText(match.getTeamBCode() + " won by " + wicketsLeft + " wickets");
                match.setCompletedTicks(0);
                return false;
            }
            if (allOut || oversComplete) {
                int firstRuns = match.getInnings1Runs() != null ? match.getInnings1Runs() : (target - 1);
                if (match.getRuns() == firstRuns) {
                    match.setResultText("Match Tied at " + firstRuns + " runs");
                } else {
                    int margin = firstRuns - match.getRuns();
                    match.setResultText(match.getTeamACode() + " won by " + margin + " runs");
                }
                match.setStatus("COMPLETED");
                match.setCompletedTicks(0);
                return false;
            }
            return false;
        }
    }

    public void resetMatchForNewCycle(CricketMatch match) {
        match.setMatchCycle(match.getMatchCycle() + 1);
        match.setCurrentInnings(1);
        match.setBattingTeamCode(match.getTeamACode());
        match.setBowlingTeamCode(match.getTeamBCode());
        match.setRuns(0);
        match.setWickets(0);
        match.setLegalBalls(0);
        match.setExtras(0);
        match.setTargetRuns(null);
        match.setInnings1Runs(null);
        match.setInnings1Wickets(null);
        match.setInnings1Balls(null);
        match.setStatus("LIVE");
        match.setResultText(null);
        match.setCompletedTicks(0);
        match.setStrikerName(INDIA_XI.get(0).name());
        match.setNonStrikerName(INDIA_XI.get(1).name());
        match.setCurrentBowlerName(AUSTRALIA_XI.get(8).name()); // Mitchell Starc opens
        match.setUpdatedAt(Instant.now());
    }

    private void swapStrike(CricketMatch match) {
        String tmp = match.getStrikerName();
        match.setStrikerName(match.getNonStrikerName());
        match.setNonStrikerName(tmp);
    }

    private String selectNextBowler(List<PlayerStat> stats, String bowlingTeam, String currentBowler, int overJustCompleted) {
        List<PlayerStat> bowlers = stats.stream()
                .filter(p -> p.getTeamCode().equals(bowlingTeam))
                .filter(p -> "BOWLER".equals(p.getPlayerRole()) || "ALLROUNDER".equals(p.getPlayerRole()))
                .filter(p -> !p.getPlayerName().equals(currentBowler))
                .filter(p -> p.getBowlingBalls() < 24) // max 4 overs in T20
                .sorted(Comparator.comparingInt(PlayerStat::getBowlingBalls)
                        .thenComparingInt(PlayerStat::getBattingOrder))
                .toList();
        if (!bowlers.isEmpty()) {
            return bowlers.get(overJustCompleted % bowlers.size()).getPlayerName();
        }
        return stats.stream()
                .filter(p -> p.getTeamCode().equals(bowlingTeam) && !p.getPlayerName().equals(currentBowler))
                .findFirst()
                .map(PlayerStat::getPlayerName)
                .orElse(currentBowler);
    }

    private PlayerStat findPlayer(List<PlayerStat> stats, String name, String teamCode) {
        return stats.stream()
                .filter(p -> p.getTeamCode().equals(teamCode) && p.getPlayerName().equals(name))
                .findFirst()
                .orElseGet(() -> stats.stream()
                        .filter(p -> p.getTeamCode().equals(teamCode))
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException("No player found for team " + teamCode)));
    }

    public static String formatOvers(int legalBalls) {
        return (legalBalls / 6) + "." + (legalBalls % 6);
    }

    public static double calculateRunRate(int runs, int legalBalls) {
        if (legalBalls <= 0) return 0.0;
        double rate = (runs * 6.0) / legalBalls;
        return Math.round(rate * 100.0) / 100.0;
    }

    public static Double calculateRequiredRunRate(CricketMatch match) {
        if (match.getCurrentInnings() != 2 || match.getTargetRuns() == null) {
            return null;
        }
        int remainingRuns = Math.max(0, match.getTargetRuns() - match.getRuns());
        int remainingBalls = Math.max(0, MAX_OVERS * 6 - match.getLegalBalls());
        if (remainingBalls == 0) return remainingRuns > 0 ? 99.99 : 0.0;
        double rrr = (remainingRuns * 6.0) / remainingBalls;
        return Math.round(rrr * 100.0) / 100.0;
    }

    public static BallEventDto toBallDto(BallEvent b) {
        return new BallEventDto(
                "ball",
                b.getSeq(),
                b.getMatchId(),
                b.getMatchCycle(),
                b.getInnings(),
                b.getOverNumber(),
                b.getBallInOver(),
                b.getLegalBallNumber(),
                b.getBatter(),
                b.getNonStriker(),
                b.getBowler(),
                b.getRuns(),
                b.getRunsOffBat(),
                b.getExtras(),
                b.getExtraType(),
                b.isLegal(),
                b.isWicket(),
                b.getWicketType(),
                b.getDismissedBatter(),
                b.getBattingTeam(),
                b.getBowlingTeam(),
                b.getTeamRuns(),
                b.getTeamWickets(),
                b.getOversDisplay(),
                b.getRunRate(),
                b.getCommentary(),
                b.getCreatedAt()
        );
    }
}
