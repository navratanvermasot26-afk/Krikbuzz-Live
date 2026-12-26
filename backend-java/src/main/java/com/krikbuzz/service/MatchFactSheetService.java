package com.krikbuzz.service;

import com.krikbuzz.dto.MatchDtos.*;
import com.krikbuzz.entity.BallEvent;
import com.krikbuzz.entity.CricketMatch;
import com.krikbuzz.entity.PlayerStat;
import com.krikbuzz.exception.ApiException;
import com.krikbuzz.repository.BallEventRepository;
import com.krikbuzz.repository.CricketMatchRepository;
import com.krikbuzz.repository.PlayerStatRepository;
import com.krikbuzz.scoring.CricketScoringService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class MatchFactSheetService {

    private final CricketMatchRepository matchRepository;
    private final PlayerStatRepository playerStatRepository;
    private final BallEventRepository ballEventRepository;

    public MatchFactSheetService(
            CricketMatchRepository matchRepository,
            PlayerStatRepository playerStatRepository,
            BallEventRepository ballEventRepository) {
        this.matchRepository = matchRepository;
        this.playerStatRepository = playerStatRepository;
        this.ballEventRepository = ballEventRepository;
    }

    public MatchStateDto getMatchState(String matchId) {
        CricketMatch match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Match not found: " + matchId));

        List<PlayerStat> stats = playerStatRepository
                .findByMatchIdAndMatchCycleAndInningsOrderByBattingOrderAsc(
                        matchId, match.getMatchCycle(), match.getCurrentInnings());

        List<BatterSummary> batters = stats.stream()
                .filter(p -> p.getTeamCode().equals(match.getBattingTeamCode()))
                .filter(p -> p.getBallsFaced() > 0 || p.isOut()
                        || p.getPlayerName().equals(match.getStrikerName())
                        || p.getPlayerName().equals(match.getNonStrikerName()))
                .map(p -> {
                    double sr = p.getBallsFaced() > 0
                            ? Math.round(((p.getRuns() * 100.0) / p.getBallsFaced()) * 10.0) / 10.0
                            : 0.0;
                    return new BatterSummary(
                            p.getPlayerName(),
                            p.getTeamCode(),
                            p.getRuns(),
                            p.getBallsFaced(),
                            p.getFours(),
                            p.getSixes(),
                            sr,
                            p.isOut(),
                            p.getDismissalText(),
                            p.getPlayerName().equals(match.getStrikerName())
                    );
                })
                .toList();

        List<BowlerSummary> bowlers = stats.stream()
                .filter(p -> p.getTeamCode().equals(match.getBowlingTeamCode()))
                .filter(p -> p.getBowlingBalls() > 0 || p.getPlayerName().equals(match.getCurrentBowlerName()))
                .map(p -> {
                    double econ = p.getBowlingBalls() > 0
                            ? Math.round(((p.getRunsConceded() * 6.0) / p.getBowlingBalls()) * 100.0) / 100.0
                            : 0.0;
                    return new BowlerSummary(
                            p.getPlayerName(),
                            p.getTeamCode(),
                            CricketScoringService.formatOvers(p.getBowlingBalls()),
                            p.getBowlingBalls(),
                            p.getRunsConceded(),
                            p.getWicketsTaken(),
                            econ,
                            p.getPlayerName().equals(match.getCurrentBowlerName())
                    );
                })
                .toList();

        List<BallEvent> recentEntities = ballEventRepository
                .findTop12ByMatchIdAndMatchCycleOrderBySeqDesc(matchId, match.getMatchCycle());
        List<BallEventDto> recentBalls = new ArrayList<>(recentEntities.stream()
                .map(CricketScoringService::toBallDto)
                .toList());
        Collections.reverse(recentBalls);

        String inn1Overs = match.getInnings1Balls() != null
                ? CricketScoringService.formatOvers(match.getInnings1Balls())
                : null;

        return new MatchStateDto(
                match.getId(),
                match.getTitle(),
                match.getTeamA(),
                match.getTeamACode(),
                match.getTeamB(),
                match.getTeamBCode(),
                match.getCurrentInnings(),
                match.getBattingTeamCode(),
                match.getBowlingTeamCode(),
                match.getRuns(),
                match.getWickets(),
                match.getLegalBalls(),
                CricketScoringService.formatOvers(match.getLegalBalls()),
                CricketScoringService.calculateRunRate(match.getRuns(), match.getLegalBalls()),
                CricketScoringService.calculateRequiredRunRate(match),
                match.getExtras(),
                match.getTargetRuns(),
                match.getInnings1Runs(),
                match.getInnings1Wickets(),
                inn1Overs,
                match.getStatus(),
                match.getResultText(),
                match.getLastSeq(),
                match.getMatchCycle(),
                match.getStrikerName(),
                match.getNonStrikerName(),
                match.getCurrentBowlerName(),
                batters,
                bowlers,
                recentBalls
        );
    }

    public Map<String, Object> buildFactSheet(String matchId) {
        MatchStateDto state = getMatchState(matchId);
        Map<String, Object> fs = new LinkedHashMap<>();
        fs.put("matchId", state.id());
        fs.put("title", state.title());
        fs.put("status", state.status());
        fs.put("innings", state.currentInnings());
        fs.put("battingTeam", state.battingTeamCode());
        fs.put("bowlingTeam", state.bowlingTeamCode());
        fs.put("runs", state.runs());
        fs.put("wickets", state.wickets());
        fs.put("overs", state.overs());
        fs.put("legalBalls", state.legalBalls());
        fs.put("runRate", state.runRate());
        fs.put("requiredRunRate", state.requiredRunRate());
        fs.put("extras", state.extras());
        fs.put("target", state.targetRuns());
        fs.put("innings1Score", state.innings1Runs() != null
                ? state.innings1Runs() + "/" + state.innings1Wickets() + " (" + state.innings1Overs() + " ov)"
                : null);
        fs.put("resultText", state.resultText());
        fs.put("striker", state.striker());
        fs.put("nonStriker", state.nonStriker());
        fs.put("currentBowler", state.currentBowler());
        fs.put("batters", state.batters());
        fs.put("bowlers", state.bowlers());
        fs.put("recentBalls", state.recentBalls());
        return fs;
    }
}
