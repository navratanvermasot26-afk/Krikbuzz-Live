package com.krikbuzz.config;

import com.krikbuzz.websocket.EventBroadcaster;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;

@Configuration
@ConditionalOnProperty(name = "krikbuzz.redis.enabled", havingValue = "true", matchIfMissing = true)
public class RedisConfig {

    private static final Logger log = LoggerFactory.getLogger(RedisConfig.class);

    private RedisMessageListenerContainer listenerContainer;
    private RedisConnectionFactory connectionFactory;

    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(
            RedisConnectionFactory connectionFactory,
            EventBroadcaster eventBroadcaster,
            @Value("${krikbuzz.redis.enabled:true}") boolean redisEnabled) {
        this.connectionFactory = connectionFactory;
        RedisMessageListenerContainer container = new RedisMessageListenerContainer() {
            @Override
            public boolean isAutoStartup() {
                return false;
            }
        };
        container.setConnectionFactory(connectionFactory);
        container.setErrorHandler(t ->
                log.debug("Redis listener notice (non-fatal fallback active): {}", t.getMessage()));
        container.setRecoveryInterval(15_000L);
        if (redisEnabled) {
            container.addMessageListener(
                    (message, pattern) -> {
                        String body = new String(message.getBody(), StandardCharsets.UTF_8);
                        eventBroadcaster.handleRemoteEnvelope(body);
                    },
                    new PatternTopic(EventBroadcaster.CHANNEL_PREFIX + "*")
            );
        }
        this.listenerContainer = container;
        return container;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startRedisListenerIfReachable() {
        if (listenerContainer == null || connectionFactory == null) {
            return;
        }
        try (RedisConnection conn = connectionFactory.getConnection()) {
            conn.ping();
            listenerContainer.start();
            log.info("Connected to Redis Pub/Sub channel '{}*'", EventBroadcaster.CHANNEL_PREFIX);
        } catch (Exception ex) {
            log.warn("Redis unavailable ({}); continuing in single-instance local WebSocket mode.", ex.getMessage());
        }
    }
}
