package com.krikbuzz;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.scoring.CricketScoringService.DeliveryOutcome;
import com.krikbuzz.service.MatchEngineService;
import com.krikbuzz.service.PredictionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class KrikbuzzIntegrationTest {

    private static Path tempDb;

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) throws Exception {
        tempDb = Files.createTempFile("krikbuzz-test-", ".db");
        registry.add("DATABASE_URL", () -> "jdbc:sqlite:" + tempDb.toAbsolutePath());
        registry.add("krikbuzz.simulator.enabled", () -> "false");
        registry.add("krikbuzz.redis.enabled", () -> "false");
        registry.add("krikbuzz.ai.url", () -> "http://localhost:59999"); // verify offline AI fallback
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private MatchEngineService matchEngineService;

    @Autowired
    private PredictionService predictionService;

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.setBearerAuth(token);
        return h;
    }

    @Test
    void fullStackFlow_AuthPredictionsChatModerationAskAndWebSocketReplay() throws Exception {
        // 1. Health endpoint
        ResponseEntity<Map> health = rest.getForEntity(baseUrl() + "/api/health", Map.class);
        assertEquals(HttpStatus.OK, health.getStatusCode());
        assertEquals("ok", health.getBody().get("status"));

        // 2. Fan signup & duplicate prevention
        String fan1Email = "fan1_" + System.nanoTime() + "@example.com";
        ResponseEntity<JsonNode> signupRes = rest.postForEntity(
                baseUrl() + "/api/auth/signup",
                Map.of("email", fan1Email, "password", "password123", "name", "Fan One"),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, signupRes.getStatusCode());
        String fan1Token = signupRes.getBody().get("token").asText();
        assertEquals("fan", signupRes.getBody().get("user").get("role").asText());

        ResponseEntity<JsonNode> dupSignup = rest.postForEntity(
                baseUrl() + "/api/auth/signup",
                Map.of("email", fan1Email, "password", "password123", "name", "Fan One"),
                JsonNode.class
        );
        assertEquals(HttpStatus.CONFLICT, dupSignup.getStatusCode());

        // 3. Seeded admin login & RBAC check
        ResponseEntity<JsonNode> adminLogin = rest.postForEntity(
                baseUrl() + "/api/auth/login",
                Map.of("email", "admin@krikbuzz.live", "password", "admin123"),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, adminLogin.getStatusCode());
        String adminToken = adminLogin.getBody().get("token").asText();
        assertEquals("admin", adminLogin.getBody().get("user").get("role").asText());

        // Fan simulate forbidden -> 403
        ResponseEntity<JsonNode> fanSim = rest.exchange(
                baseUrl() + "/api/matches/demo/simulate",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(fan1Token)),
                JsonNode.class
        );
        assertEquals(HttpStatus.FORBIDDEN, fanSim.getStatusCode());

        // 4. Prediction before Over 1 starts (11+ so random ball1 + 5 singles cannot score 10)
        ResponseEntity<JsonNode> pred1 = rest.exchange(
                baseUrl() + "/api/matches/demo/predictions",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 1, "bucket", "11+"), bearerHeaders(fan1Token)),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, pred1.getStatusCode());

        // Duplicate prediction -> 409
        ResponseEntity<JsonNode> dupPred = rest.exchange(
                baseUrl() + "/api/matches/demo/predictions",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 1, "bucket", "0-5"), bearerHeaders(fan1Token)),
                JsonNode.class
        );
        assertEquals(HttpStatus.CONFLICT, dupPred.getStatusCode());

        // Second fan predicts Over 2 ("0-5"), Fan1 also predicts Over 2 ("6-10" -> adjacent = +3 pts)
        String fan2Email = "fan2_" + System.nanoTime() + "@example.com";
        String fan2Token = rest.postForEntity(
                baseUrl() + "/api/auth/signup",
                Map.of("email", fan2Email, "password", "password123", "name", "Fan Two"),
                JsonNode.class
        ).getBody().get("token").asText();

        assertEquals(HttpStatus.OK, rest.exchange(
                baseUrl() + "/api/matches/demo/predictions",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 2, "bucket", "0-5"), bearerHeaders(fan2Token)),
                JsonNode.class
        ).getStatusCode());
        assertEquals(HttpStatus.OK, rest.exchange(
                baseUrl() + "/api/matches/demo/predictions",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 2, "bucket", "6-10"), bearerHeaders(fan1Token)),
                JsonNode.class
        ).getStatusCode());

        // Admin simulates 1st ball (ensure legal if wide/nb by bowling until legalBalls >= 1)
        ResponseEntity<JsonNode> adminSim = rest.exchange(
                baseUrl() + "/api/matches/demo/simulate",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(adminToken)),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, adminSim.getStatusCode());
        long firstSeq = adminSim.getBody().get("ball").get("seq").asLong();
        while (adminSim.getBody().get("matchState").get("legalBalls").asInt() < 1) {
            adminSim = rest.exchange(
                    baseUrl() + "/api/matches/demo/simulate",
                    HttpMethod.POST,
                    new HttpEntity<>(bearerHeaders(adminToken)),
                    JsonNode.class
            );
            firstSeq = adminSim.getBody().get("ball").get("seq").asLong();
        }

        // Locked Over 1 prediction -> 409
        ResponseEntity<JsonNode> lockedPred = rest.exchange(
                baseUrl() + "/api/matches/demo/predictions",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("innings", 1, "over", 1, "bucket", "11+"), bearerHeaders(fan2Token)),
                JsonNode.class
        );
        assertEquals(HttpStatus.CONFLICT, lockedPred.getStatusCode());

        // Complete Over 1 (5 more legal dot balls)
        for (int i = 0; i < 5; i++) {
            matchEngineService.processDelivery("demo", new DeliveryOutcome(0, 0, null, true, false, null));
        }

        // Complete Over 2 with 6 dot balls (0 runs -> bucket "0-5" -> Fan2 gets +10, Fan1 gets +3 adjacent)
        for (int i = 0; i < 6; i++) {
            matchEngineService.processDelivery("demo", new DeliveryOutcome(0, 0, null, true, false, null));
        }

        // Scoring idempotency check
        assertEquals(0, predictionService.scoreOverPredictions("demo", 1, 1, 2));

        ResponseEntity<JsonNode> leaderboard = rest.getForEntity(baseUrl() + "/api/matches/demo/leaderboard", JsonNode.class);
        assertEquals(HttpStatus.OK, leaderboard.getStatusCode());
        JsonNode entries = leaderboard.getBody().get("leaderboard");
        assertTrue(entries.size() >= 2);
        assertEquals("Fan Two", entries.get(0).get("name").asText());
        assertEquals(10, entries.get(0).get("totalPoints").asInt());
        assertEquals("Fan One", entries.get(1).get("name").asText());
        assertEquals(3, entries.get(1).get("totalPoints").asInt());

        // 5. Chat moderation (422) & rate limit (429)
        ResponseEntity<JsonNode> badChat = rest.exchange(
                baseUrl() + "/api/matches/demo/chat",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("text", "you are a fuck idiot"), bearerHeaders(fan2Token)),
                JsonNode.class
        );
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, badChat.getStatusCode());

        for (int i = 1; i <= 5; i++) {
            ResponseEntity<JsonNode> okChat = rest.exchange(
                    baseUrl() + "/api/matches/demo/chat",
                    HttpMethod.POST,
                    new HttpEntity<>(Map.of("text", "Great bowling delivery #" + i), bearerHeaders(fan1Token)),
                    JsonNode.class
            );
            assertEquals(HttpStatus.OK, okChat.getStatusCode());
        }
        ResponseEntity<JsonNode> rateLimited = rest.exchange(
                baseUrl() + "/api/matches/demo/chat",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("text", "6th message"), bearerHeaders(fan1Token)),
                JsonNode.class
        );
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, rateLimited.getStatusCode());

        ResponseEntity<JsonNode> chatHistory = rest.getForEntity(baseUrl() + "/api/matches/demo/chat", JsonNode.class);
        assertEquals(HttpStatus.OK, chatHistory.getStatusCode());
        assertEquals(5, chatHistory.getBody().get("messages").size());

        // 6. Grounded Ask the Match (fallback path)
        ResponseEntity<JsonNode> askRes = rest.postForEntity(
                baseUrl() + "/api/matches/demo/ask",
                Map.of("question", "What is the current score?"),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, askRes.getStatusCode());
        assertTrue(askRes.getBody().get("answer").asText().contains("IND"));

        // 7. WebSocket reconnect replay since=firstSeq & live broadcast without duplicates
        StandardWebSocketClient wsClient = new StandardWebSocketClient();
        List<Long> receivedBallSeqs = new CopyOnWriteArrayList<>();
        CountDownLatch replayLatch = new CountDownLatch(11); // balls 2..12

        WebSocketSession session = wsClient.execute(
                new TextWebSocketHandler() {
                    @Override
                    protected void handleTextMessage(WebSocketSession sess, TextMessage message) throws Exception {
                        JsonNode node = mapper.readTree(message.getPayload());
                        if ("ball".equals(node.path("type").asText())) {
                            receivedBallSeqs.add(node.get("seq").asLong());
                            replayLatch.countDown();
                        }
                    }
                },
                new WebSocketHttpHeaders(),
                URI.create("ws://localhost:" + port + "/ws?matchId=demo&since=" + firstSeq)
        ).get(5, TimeUnit.SECONDS);

        assertTrue(replayLatch.await(5, TimeUnit.SECONDS), "Should replay all missed balls");
        // Emit 1 live ball
        matchEngineService.processDelivery("demo", new DeliveryOutcome(4, 0, null, true, false, null));
        Thread.sleep(250);
        session.close();

        assertEquals(12, receivedBallSeqs.size());
        // Strictly ordered and duplicate-free
        Set<Long> unique = new HashSet<>(receivedBallSeqs);
        assertEquals(receivedBallSeqs.size(), unique.size());
        for (int i = 1; i < receivedBallSeqs.size(); i++) {
            assertTrue(receivedBallSeqs.get(i) > receivedBallSeqs.get(i - 1));
        }
    }
}
