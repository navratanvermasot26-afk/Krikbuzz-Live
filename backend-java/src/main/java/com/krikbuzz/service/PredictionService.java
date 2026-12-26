package com.krikbuzz.service;

import com.krikbuzz.dto.PredictionDtos.CreatePredictionRequest;
import com.krikbuzz.dto.PredictionDtos.LeaderboardEntry;
import com.krikbuzz.dto.PredictionDtos.PredictionDto;
import com.krikbuzz.entity.BallEvent;
import com.krikbuzz.entity.CricketMatch;
import com.krikbuzz.entity.Prediction;
import com.krikbuzz.exception.ApiException;
import com.krikbuzz.repository.BallEventRepository;
import com.krikbuzz.repository.CricketMatchRepository;
import com.krikbuzz.repository.PredictionRepository;
import com.krikbuzz.security.AuthenticatedUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class PredictionService {

    private final PredictionRepository predictionRepository;
    private final CricketMatchRepository matchRepository;
    private final BallEventRepository ballEventRepository;

    public PredictionService(
            PredictionRepository predictionRepository,
            CricketMatchRepository matchRepository,
            BallEventRepository ballEventRepository) {
        this.predictionRepository = predictionRepository;
        this.matchRepository = matchRepository;
        this.ballEventRepository = ballEventRepository;
    }

    @Transactional
    public PredictionDto createPrediction(String matchId, AuthenticatedUser user, CreatePredictionRequest req) {
        CricketMatch match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Match not found"));

        if (isOverLocked(match, req.innings(), req.over())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Over " + req.over() + " of innings " + req.innings() + " has already started and is locked.");
        }

        if (predictionRepository.existsByMatchIdAndMatchCycleAndUserIdAndInningsAndOverNumber(
                matchId, match.getMatchCycle(), user.id(), req.innings(), req.over())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "You have already submitted a prediction for Innings " + req.innings() + ", Over " + req.over() + ".");
        }

        Prediction prediction = new Prediction();
        prediction.setMatchId(matchId);
        prediction.setMatchCycle(match.getMatchCycle());
        prediction.setUserId(user.id());
        prediction.setUserName(user.name());
        prediction.setInnings(req.innings());
        prediction.setOverNumber(req.over());
        prediction.setBucket(req.bucket());
        prediction.setStatus("PENDING");
        prediction.setPointsAwarded(0);
        prediction.setCreatedAt(Instant.now());

        try {
            prediction = predictionRepository.saveAndFlush(prediction);
        } catch (DataIntegrityViolationException ex) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Duplicate prediction for Innings " + req.innings() + ", Over " + req.over() + ".");
        }

        return toDto(prediction, match);
    }

    public List<PredictionDto> getUserPredictions(String matchId, Long userId) {
        CricketMatch match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Match not found"));
        return predictionRepository.findByMatchIdAndUserIdOrderByCreatedAtDesc(matchId, userId)
                .stream()
                .map(p -> toDto(p, match))
                .toList();
    }

    @Transactional
    public int scoreOverPredictions(String matchId, int matchCycle, int innings, int overNumber) {
        List<Prediction> pending = predictionRepository
                .findByMatchIdAndMatchCycleAndInningsAndOverNumberAndStatus(
                        matchId, matchCycle, innings, overNumber, "PENDING");

        if (pending.isEmpty()) {
            return 0;
        }

        List<BallEvent> overBalls = ballEventRepository
                .findByMatchIdAndMatchCycleAndInningsAndOverNumberOrderBySeqAsc(
                        matchId, matchCycle, innings, overNumber);
        int actualRuns = overBalls.stream().mapToInt(BallEvent::getRuns).sum();
        String actualBucket = classifyBucket(actualRuns);
        int actualIdx = bucketIndex(actualBucket);

        Instant now = Instant.now();
        for (Prediction p : pending) {
            int predIdx = bucketIndex(p.getBucket());
            int diff = Math.abs(predIdx - actualIdx);
            if (diff == 0) {
                p.setPointsAwarded(10);
                p.setStatus("WON");
            } else if (diff == 1) {
                p.setPointsAwarded(3);
                p.setStatus("PARTIAL");
            } else {
                p.setPointsAwarded(0);
                p.setStatus("LOST");
            }
            p.setActualOverRuns(actualRuns);
            p.setScoredAt(now);
        }
        predictionRepository.saveAll(pending);
        return pending.size();
    }

    public List<LeaderboardEntry> getLeaderboard(String matchId) {
        List<Prediction> all = predictionRepository.findByMatchId(matchId);
        Map<Long, Aggregate> byUser = new HashMap<>();
        for (Prediction p : all) {
            Aggregate agg = byUser.computeIfAbsent(p.getUserId(), k -> new Aggregate(p.getUserId(), p.getUserName()));
            agg.totalPredictions++;
            agg.totalPoints += p.getPointsAwarded();
            if ("WON".equals(p.getStatus())) {
                agg.correctPredictions++;
            } else if ("PARTIAL".equals(p.getStatus())) {
                agg.partialPredictions++;
            }
        }

        List<Aggregate> sorted = byUser.values().stream()
                .sorted(Comparator.comparingInt((Aggregate a) -> a.totalPoints).reversed()
                        .thenComparing(Comparator.comparingInt((Aggregate a) -> a.correctPredictions).reversed())
                        .thenComparing(a -> a.name, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<LeaderboardEntry> result = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            Aggregate a = sorted.get(i);
            result.add(new LeaderboardEntry(
                    i + 1,
                    a.userId,
                    a.name,
                    a.totalPoints,
                    a.correctPredictions,
                    a.partialPredictions,
                    a.totalPredictions
            ));
        }
        return result;
    }

    public static boolean isOverLocked(CricketMatch match, int innings, int over) {
        if (!"LIVE".equals(match.getStatus())) {
            return true;
        }
        if (innings < match.getCurrentInnings()) {
            return true;
        }
        if (innings > match.getCurrentInnings()) {
            return false;
        }
        int firstBallOfOver = (over - 1) * 6 + 1;
        return match.getLegalBalls() >= firstBallOfOver;
    }

    public static String classifyBucket(int runs) {
        if (runs <= 5) return "0-5";
        if (runs <= 10) return "6-10";
        return "11+";
    }

    private static int bucketIndex(String bucket) {
        return switch (bucket) {
            case "0-5" -> 0;
            case "6-10" -> 1;
            case "11+" -> 2;
            default -> throw new IllegalArgumentException("Unknown bucket: " + bucket);
        };
    }

    private PredictionDto toDto(Prediction p, CricketMatch match) {
        boolean locked = p.getMatchCycle() != match.getMatchCycle()
                || isOverLocked(match, p.getInnings(), p.getOverNumber());
        return new PredictionDto(
                p.getId(),
                p.getMatchId(),
                p.getMatchCycle(),
                p.getInnings(),
                p.getOverNumber(),
                p.getBucket(),
                p.getStatus(),
                p.getPointsAwarded(),
                p.getActualOverRuns(),
                locked,
                p.getCreatedAt(),
                p.getScoredAt()
        );
    }

    private static final class Aggregate {
        final Long userId;
        final String name;
        int totalPoints;
        int correctPredictions;
        int partialPredictions;
        int totalPredictions;

        Aggregate(Long userId, String name) {
            this.userId = userId;
            this.name = name;
        }
    }
}
