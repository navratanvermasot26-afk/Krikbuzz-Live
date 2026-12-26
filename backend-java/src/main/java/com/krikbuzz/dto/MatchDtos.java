package com.krikbuzz.dto;

import java.time.Instant;
import java.util.List;

public class MatchDtos {

    public record BatterSummary(
            String name,
            String team,
            int runs,
            int balls,
            int fours,
            int sixes,
            double strikeRate,
            boolean out,
            String dismissalText,
            boolean onStrike
    ) {}

    public record BowlerSummary(
            String name,
            String team,
            String overs,
            int balls,
            int runsConceded,
            int wickets,
            double economy,
            boolean current
    ) {}

    public record BallEventDto(
            String type,
            long seq,
            String matchId,
            int matchCycle,
            int innings,
            int over,
            int ballInOver,
            int legalBallNumber,
            String batter,
            String nonStriker,
            String bowler,
            int runs,
            int runsOffBat,
            int extras,
            String extraType,
            boolean legal,
            boolean wicket,
            String wicketType,
            String dismissedBatter,
            String battingTeam,
            String bowlingTeam,
            int teamRuns,
            int teamWickets,
            String overs,
            double runRate,
            String commentary,
            Instant createdAt
    ) {}

    public record MatchStateDto(
            String id,
            String title,
            String teamA,
            String teamACode,
            String teamB,
            String teamBCode,
            int currentInnings,
            String battingTeamCode,
            String bowlingTeamCode,
            int runs,
            int wickets,
            int legalBalls,
            String overs,
            double runRate,
            Double requiredRunRate,
            int extras,
            Integer targetRuns,
            Integer innings1Runs,
            Integer innings1Wickets,
            String innings1Overs,
            String status,
            String resultText,
            long lastSeq,
            int matchCycle,
            String striker,
            String nonStriker,
            String currentBowler,
            List<BatterSummary> batters,
            List<BowlerSummary> bowlers,
            List<BallEventDto> recentBalls
    ) {}
}
