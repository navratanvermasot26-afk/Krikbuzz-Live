package com.krikbuzz.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.dto.AskDtos.AskResponse;
import com.krikbuzz.dto.AskDtos.InningsSummaryResponse;
import com.krikbuzz.entity.BallEvent;
import com.krikbuzz.repository.BallEventRepository;
import com.krikbuzz.websocket.EventBroadcaster;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class AiBridgeService {

    private static final Logger log = LoggerFactory.getLogger(AiBridgeService.class);
    private static final Pattern LOCAL_PROFANITY = Pattern.compile(
            "\\b(fuck|shit|bitch|asshole|bastard|cunt|motherfucker|idiot|moron|scam|kill\\s+yourself|kys|chutiya|madarchod)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final BallEventRepository ballEventRepository;
    private final EventBroadcaster eventBroadcaster;
    private final MatchFactSheetService factSheetService;
    private final String aiBaseUrl;
    private final Duration requestTimeout;

    public AiBridgeService(
            ObjectMapper objectMapper,
            BallEventRepository ballEventRepository,
            EventBroadcaster eventBroadcaster,
            MatchFactSheetService factSheetService,
            @Value("${krikbuzz.ai.url:http://localhost:8001}") String aiBaseUrl,
            @Value("${krikbuzz.ai.timeout-ms:4000}") long timeoutMs) {
        this.objectMapper = objectMapper;
        this.ballEventRepository = ballEventRepository;
        this.eventBroadcaster = eventBroadcaster;
        this.factSheetService = factSheetService;
        this.aiBaseUrl = aiBaseUrl.replaceAll("/+$", "");
        this.requestTimeout = Duration.ofMillis(Math.max(1000L, timeoutMs));
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(1500))
                .build();
    }

    public record ModerationResult(boolean allowed, String reason, String source) {}

    @Async("aiTaskExecutor")
    public void generateAndBroadcastCommentary(BallEvent ball) {
        String commentaryText = fetchCommentaryFromPython(ball);
        if (commentaryText == null || commentaryText.isBlank()) {
            commentaryText = localFallbackCommentary(ball);
        }

        try {
            String finalCommentary = commentaryText;
            ballEventRepository.findByMatchIdAndSeq(ball.getMatchId(), ball.getSeq())
                    .ifPresent(entity -> {
                        entity.setCommentary(finalCommentary);
                        ballEventRepository.save(entity);
                    });

            Map<String, Object> event = Map.of(
                    "type", "commentary",
                    "seq", ball.getSeq(),
                    "matchId", ball.getMatchId(),
                    "commentary", finalCommentary
            );
            eventBroadcaster.publish(
                    ball.getMatchId(),
                    "commentary",
                    ball.getSeq(),
                    "commentary:" + ball.getMatchId() + ":" + ball.getSeq(),
                    event
            );
        } catch (Exception e) {
            log.warn("Failed to persist/broadcast commentary for seq {}: {}", ball.getSeq(), e.getMessage());
        }
    }

    private String fetchCommentaryFromPython(BallEvent ball) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("seq", ball.getSeq());
            payload.put("innings", ball.getInnings());
            payload.put("over", ball.getOverNumber());
            payload.put("ballInOver", ball.getBallInOver());
            payload.put("batter", ball.getBatter());
            payload.put("bowler", ball.getBowler());
            payload.put("runs", ball.getRuns());
            payload.put("runsOffBat", ball.getRunsOffBat());
            payload.put("extras", ball.getExtras());
            payload.put("extraType", ball.getExtraType());
            payload.put("wicket", ball.isWicket());
            payload.put("wicketType", ball.getWicketType());
            payload.put("dismissedBatter", ball.getDismissedBatter());
            payload.put("battingTeam", ball.getBattingTeam());
            payload.put("bowlingTeam", ball.getBowlingTeam());
            payload.put("teamRuns", ball.getTeamRuns());
            payload.put("teamWickets", ball.getTeamWickets());

            JsonNode res = postJson("/ai/commentary", payload);
            if (res != null && res.hasNonNull("commentary")) {
                return res.get("commentary").asText();
            }
        } catch (Exception e) {
            log.debug("AI commentary fallback for seq {}: {}", ball.getSeq(), e.getMessage());
        }
        return null;
    }

    public ModerationResult moderateChat(String userName, String text) {
        try {
            JsonNode res = postJson("/ai/moderate", Map.of("userName", userName, "text", text));
            if (res != null && res.has("allowed")) {
                return new ModerationResult(
                        res.get("allowed").asBoolean(true),
                        res.path("reason").asText("ok"),
                        res.path("source").asText("ai")
                );
            }
        } catch (Exception e) {
            log.warn("Python moderation unreachable, using Java deterministic fallback: {}", e.getMessage());
        }
        return localFallbackModeration(text);
    }

    public AskResponse askMatch(String matchId, String question) {
        Map<String, Object> factSheet = factSheetService.buildFactSheet(matchId);
        try {
            JsonNode res = postJson("/ai/ask", Map.of("question", question, "factSheet", factSheet));
            if (res != null && res.hasNonNull("answer")) {
                return new AskResponse(
                        res.get("answer").asText(),
                        res.path("source").asText("ai")
                );
            }
        } catch (Exception e) {
            log.warn("Python /ai/ask unreachable, using grounded local fallback: {}", e.getMessage());
        }
        return localFallbackAsk(question, factSheet);
    }

    public InningsSummaryResponse inningsSummary(String matchId) {
        Map<String, Object> factSheet = factSheetService.buildFactSheet(matchId);
        try {
            JsonNode res = postJson("/ai/innings-summary", Map.of("factSheet", factSheet));
            if (res != null && res.hasNonNull("summary") && res.has("highlights")) {
                List<String> highlights = new ArrayList<>();
                res.get("highlights").forEach(n -> highlights.add(n.asText()));
                return new InningsSummaryResponse(
                        res.get("summary").asText(),
                        highlights,
                        res.path("source").asText("ai")
                );
            }
        } catch (Exception e) {
            log.warn("Python /ai/innings-summary unreachable, using local fallback: {}", e.getMessage());
        }
        return new InningsSummaryResponse(
                String.format("%s are %s/%s in %s overs (RR %s).",
                        factSheet.get("battingTeam"), factSheet.get("runs"),
                        factSheet.get("wickets"), factSheet.get("overs"), factSheet.get("runRate")),
                List.of(
                        "Current run rate stands at " + factSheet.get("runRate") + " with " + factSheet.get("extras") + " extras.",
                        "At the crease: " + factSheet.get("striker") + " and " + factSheet.get("nonStriker") + ".",
                        "Current bowler: " + factSheet.get("currentBowler") + "."
                ),
                "local-fallback"
        );
    }

    private JsonNode postJson(String path, Object body) throws Exception {
        String json = objectMapper.writeValueAsString(body);
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(aiBaseUrl + path))
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        HttpResponse<String> response = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 200 && response.statusCode() < 300) {
            return objectMapper.readTree(response.body());
        }
        throw new IllegalStateException("AI service returned HTTP " + response.statusCode());
    }

    private ModerationResult localFallbackModeration(String text) {
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.isEmpty()) {
            return new ModerationResult(false, "Message cannot be empty.", "local-fallback");
        }
        if (LOCAL_PROFANITY.matcher(trimmed).find() || trimmed.contains("http://") || trimmed.contains("https://")) {
            return new ModerationResult(false, "Message violates community guidelines.", "local-fallback");
        }
        return new ModerationResult(true, "ok", "local-fallback");
    }

    private AskResponse localFallbackAsk(String question, Map<String, Object> fs) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        if (q.contains("score")) {
            return new AskResponse(
                    fs.get("battingTeam") + " is " + fs.get("runs") + "/" + fs.get("wickets")
                            + " in " + fs.get("overs") + " overs.",
                    "local-fallback"
            );
        }
        if (q.contains("run rate")) {
            return new AskResponse("The current run rate is " + fs.get("runRate") + ".", "local-fallback");
        }
        if (q.contains("wicket")) {
            return new AskResponse(fs.get("wickets") + " wicket(s) have fallen so far.", "local-fallback");
        }
        return new AskResponse(
                fs.get("battingTeam") + " " + fs.get("runs") + "/" + fs.get("wickets")
                        + " (" + fs.get("overs") + " ov, RR " + fs.get("runRate") + ").",
                "local-fallback"
        );
    }

    private String localFallbackCommentary(BallEvent b) {
        if (b.isWicket()) {
            return "WICKET! " + b.getBowler() + " dismisses " + b.getBatter() + " (" + b.getWicketType() + ")!";
        }
        if ("WIDE".equals(b.getExtraType())) {
            return "Wide delivery from " + b.getBowler() + "; " + b.getExtras() + " extra added.";
        }
        if ("NO_BALL".equals(b.getExtraType())) {
            return "No-ball from " + b.getBowler() + "; " + b.getRuns() + " total runs added.";
        }
        if (b.getRunsOffBat() == 6) {
            return "SIX! " + b.getBatter() + " launches " + b.getBowler() + " into the stands!";
        }
        if (b.getRunsOffBat() == 4) {
            return "FOUR! " + b.getBatter() + " drills " + b.getBowler() + " to the boundary!";
        }
        if (b.getRuns() == 0) {
            return "Dot ball — tight bowling from " + b.getBowler() + " to " + b.getBatter() + ".";
        }
        return b.getBatter() + " picks up " + b.getRuns() + " run(s) off " + b.getBowler() + ".";
    }
}
