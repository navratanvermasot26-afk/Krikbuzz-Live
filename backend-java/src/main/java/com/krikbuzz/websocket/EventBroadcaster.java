package com.krikbuzz.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class EventBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(EventBroadcaster.class);
    public static final String CHANNEL_PREFIX = "krikbuzz:match:";

    private final String instanceId = UUID.randomUUID().toString();
    private final MatchWebSocketHub hub;
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;
    private final boolean redisEnabled;
    private final AtomicLong lastRedisWarnEpochMs = new AtomicLong(0L);

    public record RedisEnvelope(
            String originInstanceId,
            String matchId,
            String type,
            long seq,
            String eventId,
            String payload
    ) {}

    public EventBroadcaster(
            MatchWebSocketHub hub,
            ObjectMapper objectMapper,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            @Value("${krikbuzz.redis.enabled:true}") boolean redisEnabled) {
        this.hub = hub;
        this.objectMapper = objectMapper;
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
        this.redisEnabled = redisEnabled;
    }

    public void publish(String matchId, String type, long seq, String eventId, Object payloadObj) {
        try {
            String payloadJson = payloadObj instanceof String s ? s : objectMapper.writeValueAsString(payloadObj);
            // Deliver locally first for sub-millisecond local fanout
            hub.broadcastLocal(matchId, type, seq, eventId, payloadJson);

            // Distribute across instances via Redis Pub/Sub when available
            if (redisEnabled && redisTemplate != null) {
                try {
                    String envelope = objectMapper.writeValueAsString(
                            new RedisEnvelope(instanceId, matchId, type, seq, eventId, payloadJson));
                    redisTemplate.convertAndSend(CHANNEL_PREFIX + matchId, envelope);
                } catch (Exception redisEx) {
                    long now = System.currentTimeMillis();
                    long prev = lastRedisWarnEpochMs.get();
                    if (now - prev > 60_000 && lastRedisWarnEpochMs.compareAndSet(prev, now)) {
                        log.warn("Redis Pub/Sub unavailable ({}); continuing with local WebSocket hub.", redisEx.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to broadcast event {}: {}", eventId, e.getMessage());
        }
    }

    public void handleRemoteEnvelope(String envelopeJson) {
        try {
            RedisEnvelope env = objectMapper.readValue(envelopeJson, RedisEnvelope.class);
            if (instanceId.equals(env.originInstanceId())) {
                return;
            }
            hub.broadcastLocal(env.matchId(), env.type(), env.seq(), env.eventId(), env.payload());
        } catch (Exception e) {
            log.warn("Failed to process Redis Pub/Sub envelope: {}", e.getMessage());
        }
    }

    public Map<String, Object> getRealtimeStatus(String matchId) {
        return Map.of(
                "instanceId", instanceId,
                "activeConnections", hub.getActiveConnectionCount(matchId),
                "redisConfigured", redisEnabled && redisTemplate != null
        );
    }
}
