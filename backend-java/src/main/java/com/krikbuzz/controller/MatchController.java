package com.krikbuzz.controller;

import com.krikbuzz.dto.AskDtos.AskRequest;
import com.krikbuzz.dto.AskDtos.AskResponse;
import com.krikbuzz.dto.AskDtos.InningsSummaryResponse;
import com.krikbuzz.dto.ChatDtos.ChatMessageDto;
import com.krikbuzz.dto.ChatDtos.SendChatRequest;
import com.krikbuzz.dto.MatchDtos.BallEventDto;
import com.krikbuzz.dto.MatchDtos.MatchStateDto;
import com.krikbuzz.dto.PredictionDtos.CreatePredictionRequest;
import com.krikbuzz.dto.PredictionDtos.LeaderboardEntry;
import com.krikbuzz.dto.PredictionDtos.PredictionDto;
import com.krikbuzz.entity.CricketMatch;
import com.krikbuzz.repository.CricketMatchRepository;
import com.krikbuzz.security.AuthenticatedUser;
import com.krikbuzz.service.*;
import com.krikbuzz.websocket.EventBroadcaster;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final CricketMatchRepository matchRepository;
    private final MatchFactSheetService factSheetService;
    private final MatchEngineService matchEngineService;
    private final PredictionService predictionService;
    private final ChatService chatService;
    private final AiBridgeService aiBridgeService;
    private final EventBroadcaster eventBroadcaster;

    public MatchController(
            CricketMatchRepository matchRepository,
            MatchFactSheetService factSheetService,
            MatchEngineService matchEngineService,
            PredictionService predictionService,
            ChatService chatService,
            AiBridgeService aiBridgeService,
            EventBroadcaster eventBroadcaster) {
        this.matchRepository = matchRepository;
        this.factSheetService = factSheetService;
        this.matchEngineService = matchEngineService;
        this.predictionService = predictionService;
        this.chatService = chatService;
        this.aiBridgeService = aiBridgeService;
        this.eventBroadcaster = eventBroadcaster;
    }

    @GetMapping
    public Map<String, Object> listMatches() {
        List<MatchStateDto> matches = matchRepository.findAll().stream()
                .map(CricketMatch::getId)
                .map(factSheetService::getMatchState)
                .toList();
        return Map.of("matches", matches);
    }

    @GetMapping("/{id}")
    public MatchStateDto getMatch(@PathVariable String id) {
        return factSheetService.getMatchState(id);
    }

    @GetMapping("/{id}/balls")
    public Map<String, List<BallEventDto>> getBalls(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") long since) {
        return Map.of("balls", matchEngineService.getBallsSince(id, since));
    }

    @PostMapping("/{id}/predictions")
    public ResponseEntity<PredictionDto> createPrediction(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreatePredictionRequest request) {
        return ResponseEntity.ok(predictionService.createPrediction(id, user, request));
    }

    @GetMapping("/{id}/predictions")
    public Map<String, Object> getUserPredictions(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return Map.of("predictions", predictionService.getUserPredictions(id, user.id()));
    }

    @GetMapping("/{id}/leaderboard")
    public Map<String, Object> getLeaderboard(@PathVariable String id) {
        List<LeaderboardEntry> entries = predictionService.getLeaderboard(id);
        return Map.of("leaderboard", entries);
    }

    @GetMapping("/{id}/chat")
    public Map<String, Object> getChat(@PathVariable String id) {
        return Map.of("messages", chatService.getRecentMessages(id));
    }

    @PostMapping("/{id}/chat")
    public ResponseEntity<ChatMessageDto> postChat(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody SendChatRequest request) {
        return ResponseEntity.ok(chatService.postMessage(id, user, request));
    }

    @PostMapping("/{id}/ask")
    public ResponseEntity<AskResponse> askMatch(
            @PathVariable String id,
            @Valid @RequestBody AskRequest request) {
        return ResponseEntity.ok(aiBridgeService.askMatch(id, request.question()));
    }

    @PostMapping("/{id}/innings-summary")
    public ResponseEntity<InningsSummaryResponse> inningsSummary(@PathVariable String id) {
        return ResponseEntity.ok(aiBridgeService.inningsSummary(id));
    }

    @PostMapping("/{id}/simulate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> simulateBall(@PathVariable String id) {
        BallEventDto ball = matchEngineService.simulateSingleBall(id);
        MatchStateDto state = factSheetService.getMatchState(id);
        return ResponseEntity.ok(Map.of(
                "ball", ball,
                "matchState", state,
                "realtime", eventBroadcaster.getRealtimeStatus(id)
        ));
    }
}
