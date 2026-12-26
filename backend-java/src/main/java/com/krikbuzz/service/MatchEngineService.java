package com.krikbuzz.service;

import com.krikbuzz.dto.MatchDtos.BallEventDto;
import com.krikbuzz.dto.MatchDtos.MatchStateDto;
import com.krikbuzz.dto.PredictionDtos.LeaderboardEntry;
import com.krikbuzz.entity.BallEvent;
import com.krikbuzz.entity.CricketMatch;
import com.krikbuzz.entity.PlayerStat;
import com.krikbuzz.exception.ApiException;
import com.krikbuzz.repository.BallEventRepository;
import com.krikbuzz.repository.CricketMatchRepository;
import com.krikbuzz.repository.PlayerStatRepository;
import com.krikbuzz.scoring.CricketScoringService;
import com.krikbuzz.scoring.CricketScoringService.DeliveryOutcome;
import com.krikbuzz.websocket.EventBroadcaster;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class MatchEngineService {

    private static final String[] WICKET_TYPES = {"Caught", "Bowled", "LBW", "Caught", "Run Out", "Stumped"};

    private final ConcurrentHashMap<String, ReentrantLock> matchLocks = new ConcurrentHashMap<>();

    private final CricketMatchRepository matchRepository;
    private final PlayerStatRepository playerStatRepository;
    private final BallEventRepository ballEventRepository;
    private final CricketScoringService scoringService;
    private final PredictionService predictionService;
    private final MatchFactSheetService factSheetService;
    private final AiBridgeService aiBridgeService;
    private final EventBroadcaster eventBroadcaster;
    private final TransactionTemplate transactionTemplate;

    public MatchEngineService(
            CricketMatchRepository matchRepository,
            PlayerStatRepository playerStatRepository,
            BallEventRepository ballEventRepository,
            CricketScoringService scoringService,
            PredictionService predictionService,
            MatchFactSheetService factSheetService,
            AiBridgeService aiBridgeService,
            EventBroadcaster eventBroadcaster,
            TransactionTemplate transactionTemplate) {
        this.matchRepository = matchRepository;
        this.playerStatRepository = playerStatRepository;
        this.ballEventRepository = ballEventRepository;
        this.scoringService = scoringService;
        this.predictionService = predictionService;
        this.factSheetService = factSheetService;
        this.aiBridgeService = aiBridgeService;
        this.eventBroadcaster = eventBroadcaster;
        this.transactionTemplate = transactionTemplate;
    }

    private record CommitResult(
            BallEvent ball,
            BallEventDto ballDto,
            MatchStateDto matchState,
            boolean overCompleted,
            List<LeaderboardEntry> leaderboard
    ) {}

    public BallEventDto simulateSingleBall(String matchId) {
        return processDelivery(matchId, null);
    }

    public BallEventDto processDelivery(String matchId, DeliveryOutcome forcedOutcome) {
        ReentrantLock lock = matchLocks.computeIfAbsent(matchId, k -> new ReentrantLock());
        lock.lock();
        CommitResult result;
        try {
            result = transactionTemplate.execute(status -> {
                CricketMatch match = matchRepository.findById(matchId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Match not found: " + matchId));

                // If previous match finished, pause 1 tick if scheduled, or reset immediately on forced simulate
                if ("COMPLETED".equals(match.getStatus())) {
                    if (forcedOutcome == null && match.getCompletedTicks() < 1) {
                        match.setCompletedTicks(match.getCompletedTicks() + 1);
                        matchRepository.save(match);
                        return null;
                    }
                    scoringService.resetMatchForNewCycle(match);
                    matchRepository.save(match);
                    playerStatRepository.saveAll(
                            scoringService.createInitialStatsForInnings(matchId, match.getMatchCycle(), 1)
                    );
                }

                List<PlayerStat> inningsStats = playerStatRepository
                        .findByMatchIdAndMatchCycleAndInningsOrderByBattingOrderAsc(
                                matchId, match.getMatchCycle(), match.getCurrentInnings());
                if (inningsStats.isEmpty()) {
                    inningsStats = playerStatRepository.saveAll(
                            scoringService.createInitialStatsForInnings(
                                    matchId, match.getMatchCycle(), match.getCurrentInnings())
                    );
                }

                DeliveryOutcome outcome = forcedOutcome != null ? forcedOutcome : generateRealisticOutcome();
                long nextSeq = match.getLastSeq() + 1;
                int activeInnings = match.getCurrentInnings();
                int activeCycle = match.getMatchCycle();

                BallEvent ball = scoringService.applyDelivery(match, inningsStats, outcome, nextSeq);
                ball = ballEventRepository.saveAndFlush(ball);
                playerStatRepository.saveAll(inningsStats);

                boolean overCompleted = ball.isLegal() && ball.getLegalBallNumber() > 0 && ball.getLegalBallNumber() % 6 == 0;
                List<LeaderboardEntry> updatedLeaderboard = null;
                if (overCompleted) {
                    int scoredCount = predictionService.scoreOverPredictions(
                            matchId, activeCycle, activeInnings, ball.getOverNumber());
                    if (scoredCount > 0) {
                        updatedLeaderboard = predictionService.getLeaderboard(matchId);
                    }
                }

                boolean movedToInnings2 = scoringService.checkInningsOrMatchCompletion(match);
                matchRepository.saveAndFlush(match);

                if (movedToInnings2) {
                    playerStatRepository.saveAll(
                            scoringService.createInitialStatsForInnings(matchId, match.getMatchCycle(), 2)
                    );
                }

                MatchStateDto stateDto = factSheetService.getMatchState(matchId);
                return new CommitResult(ball, CricketScoringService.toBallDto(ball), stateDto, overCompleted, updatedLeaderboard);
            });
        } finally {
            lock.unlock();
        }

        if (result == null) {
            return null;
        }

        // Persist-before-broadcast guarantee: transaction is committed now!
        Map<String, Object> ballPayload = new LinkedHashMap<>();
        ballPayload.put("type", "ball");
        ballPayload.put("seq", result.ballDto().seq());
        ballPayload.put("matchId", result.ballDto().matchId());
        ballPayload.put("matchCycle", result.ballDto().matchCycle());
        ballPayload.put("innings", result.ballDto().innings());
        ballPayload.put("over", result.ballDto().over());
        ballPayload.put("ballInOver", result.ballDto().ballInOver());
        ballPayload.put("legalBallNumber", result.ballDto().legalBallNumber());
        ballPayload.put("batter", result.ballDto().batter());
        ballPayload.put("nonStriker", result.ballDto().nonStriker());
        ballPayload.put("bowler", result.ballDto().bowler());
        ballPayload.put("runs", result.ballDto().runs());
        ballPayload.put("runsOffBat", result.ballDto().runsOffBat());
        ballPayload.put("extras", result.ballDto().extras());
        ballPayload.put("extraType", result.ballDto().extraType());
        ballPayload.put("legal", result.ballDto().legal());
        ballPayload.put("wicket", result.ballDto().wicket());
        ballPayload.put("wicketType", result.ballDto().wicketType());
        ballPayload.put("dismissedBatter", result.ballDto().dismissedBatter());
        ballPayload.put("battingTeam", result.ballDto().battingTeam());
        ballPayload.put("bowlingTeam", result.ballDto().bowlingTeam());
        ballPayload.put("teamRuns", result.ballDto().teamRuns());
        ballPayload.put("teamWickets", result.ballDto().teamWickets());
        ballPayload.put("overs", result.ballDto().overs());
        ballPayload.put("runRate", result.ballDto().runRate());
        ballPayload.put("createdAt", result.ballDto().createdAt());
        ballPayload.put("matchState", result.matchState());

        eventBroadcaster.publish(
                matchId,
                "ball",
                result.ballDto().seq(),
                "ball:" + matchId + ":" + result.ballDto().seq(),
                ballPayload
        );

        if (result.leaderboard() != null) {
            eventBroadcaster.publish(
                    matchId,
                    "leaderboard_update",
                    result.ballDto().seq(),
                    "leaderboard:" + matchId + ":" + result.ballDto().seq(),
                    Map.of(
                            "type", "leaderboard_update",
                            "matchId", matchId,
                            "seq", result.ballDto().seq(),
                            "leaderboard", result.leaderboard()
                    )
            );
        }

        // Async AI commentary never blocks scoreboard or ball broadcast
        aiBridgeService.generateAndBroadcastCommentary(result.ball());
        return result.ballDto();
    }

    public List<BallEventDto> getBallsSince(String matchId, long since) {
        if (!matchRepository.existsById(matchId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Match not found: " + matchId);
        }
        return ballEventRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, since)
                .stream()
                .map(CricketScoringService::toBallDto)
                .toList();
    }

    private DeliveryOutcome generateRealisticOutcome() {
        int roll = ThreadLocalRandom.current().nextInt(100);
        if (roll < 28) {
            return new DeliveryOutcome(0, 0, null, true, false, null);
        } else if (roll < 62) {
            return new DeliveryOutcome(1, 0, null, true, false, null);
        } else if (roll < 74) {
            return new DeliveryOutcome(2, 0, null, true, false, null);
        } else if (roll < 77) {
            return new DeliveryOutcome(3, 0, null, true, false, null);
        } else if (roll < 88) {
            return new DeliveryOutcome(4, 0, null, true, false, null);
        } else if (roll < 93) {
            return new DeliveryOutcome(6, 0, null, true, false, null);
        } else if (roll < 96) {
            return new DeliveryOutcome(0, 1, "WIDE", false, false, null);
        } else if (roll < 98) {
            int batRuns = ThreadLocalRandom.current().nextBoolean() ? 1 : 4;
            return new DeliveryOutcome(batRuns, 1, "NO_BALL", false, false, null);
        } else {
            String wType = WICKET_TYPES[ThreadLocalRandom.current().nextInt(WICKET_TYPES.length)];
            return new DeliveryOutcome(0, 0, null, true, true, wType);
        }
    }
}
