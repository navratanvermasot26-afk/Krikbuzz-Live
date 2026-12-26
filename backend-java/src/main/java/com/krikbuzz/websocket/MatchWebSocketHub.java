package com.krikbuzz.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.dto.MatchDtos.BallEventDto;
import com.krikbuzz.entity.BallEvent;
import com.krikbuzz.repository.BallEventRepository;
import com.krikbuzz.scoring.CricketScoringService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class MatchWebSocketHub {

    private static final Logger log = LoggerFactory.getLogger(MatchWebSocketHub.class);

    private final ConcurrentHashMap<String, Set<MatchSession>> sessionsByMatch = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, MatchSession> sessionIndex = new ConcurrentHashMap<>();

    private final BallEventRepository ballEventRepository;
    private final ObjectMapper objectMapper;

    public MatchWebSocketHub(BallEventRepository ballEventRepository, ObjectMapper objectMapper) {
        this.ballEventRepository = ballEventRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Zero-gap reconnect algorithm:
     * 1. Register session in replaying state before DB read so live events are buffered.
     * 2. Load persisted balls with seq > since in ascending order.
     * 3. Replay missed balls, update lastSentSeq after each delivery.
     * 4. Flush buffered live events with seq > lastSentSeq.
     * 5. Transition to live mode atomically under session sendLock.
     */
    public void registerAndReplay(WebSocketSession wsSession, String matchId, long since) {
        MatchSession matchSession = new MatchSession(wsSession, matchId, since);
        sessionIndex.put(wsSession.getId(), matchSession);
        sessionsByMatch.computeIfAbsent(matchId, k -> ConcurrentHashMap.newKeySet()).add(matchSession);

        try {
            List<BallEvent> missedBalls = ballEventRepository
                    .findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, since);

            matchSession.getSendLock().lock();
            try {
                for (BallEvent ball : missedBalls) {
                    if (!wsSession.isOpen()) {
                        return;
                    }
                    BallEventDto dto = CricketScoringService.toBallDto(ball);
                    String json = objectMapper.writeValueAsString(dto);
                    matchSession.markAndSendIfNew("ball", ball.getSeq(), "ball:" + matchId + ":" + ball.getSeq(), json);
                }

                MatchSession.BufferedEvent buffered;
                while ((buffered = matchSession.pollReplayBuffer()) != null) {
                    if (!wsSession.isOpen()) {
                        return;
                    }
                    matchSession.markAndSendIfNew(buffered.type(), buffered.seq(), buffered.eventId(), buffered.json());
                }

                matchSession.setReplaying(false);
            } finally {
                matchSession.getSendLock().unlock();
            }
        } catch (Exception e) {
            log.warn("WebSocket replay failed for session {}: {}", wsSession.getId(), e.getMessage());
            removeSession(wsSession.getId());
        }
    }

    public void broadcastLocal(String matchId, String type, long seq, String eventId, String json) {
        Set<MatchSession> sessions = sessionsByMatch.get(matchId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        for (MatchSession ms : sessions) {
            if (!ms.getSession().isOpen()) {
                removeSession(ms.getSession().getId());
                continue;
            }
            ms.getSendLock().lock();
            try {
                if (ms.isReplaying()) {
                    ms.enqueueForReplayFlush(new MatchSession.BufferedEvent(type, seq, eventId, json));
                } else {
                    ms.markAndSendIfNew(type, seq, eventId, json);
                }
            } catch (Exception e) {
                log.debug("Closing failed WebSocket session {}: {}", ms.getSession().getId(), e.getMessage());
                removeSession(ms.getSession().getId());
            } finally {
                ms.getSendLock().unlock();
            }
        }
    }

    public void removeSession(String sessionId) {
        MatchSession removed = sessionIndex.remove(sessionId);
        if (removed != null) {
            Set<MatchSession> set = sessionsByMatch.get(removed.getMatchId());
            if (set != null) {
                set.remove(removed);
            }
        }
    }

    public int getActiveConnectionCount(String matchId) {
        Set<MatchSession> set = sessionsByMatch.get(matchId);
        return set == null ? 0 : set.size();
    }
}
