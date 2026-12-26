package com.krikbuzz.websocket;

import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

public class MatchSession {

    public record BufferedEvent(String type, long seq, String eventId, String json) {}

    private static final int MAX_DEDUP_KEYS = 512;

    private final WebSocketSession session;
    private final String matchId;
    private final ReentrantLock sendLock = new ReentrantLock();
    private final Deque<BufferedEvent> replayBuffer = new ArrayDeque<>();
    private final Deque<String> dedupQueue = new ArrayDeque<>();
    private final Set<String> dedupSet = new HashSet<>();

    private boolean replaying = true;
    private long lastSentSeq;

    public MatchSession(WebSocketSession session, String matchId, long since) {
        this.session = session;
        this.matchId = matchId;
        this.lastSentSeq = since;
    }

    public WebSocketSession getSession() {
        return session;
    }

    public String getMatchId() {
        return matchId;
    }

    public ReentrantLock getSendLock() {
        return sendLock;
    }

    public boolean isReplaying() {
        return replaying;
    }

    public void setReplaying(boolean replaying) {
        this.replaying = replaying;
    }

    public long getLastSentSeq() {
        return lastSentSeq;
    }

    public void setLastSentSeq(long lastSentSeq) {
        this.lastSentSeq = lastSentSeq;
    }

    public void enqueueForReplayFlush(BufferedEvent event) {
        replayBuffer.addLast(event);
    }

    public BufferedEvent pollReplayBuffer() {
        return replayBuffer.pollFirst();
    }

    public boolean markAndSendIfNew(String type, long seq, String eventId, String json) throws IOException {
        if (!session.isOpen()) {
            return false;
        }
        if ("ball".equals(type) && seq <= lastSentSeq) {
            return false;
        }
        if (eventId != null && !dedupSet.add(eventId)) {
            return false;
        }
        if (eventId != null) {
            dedupQueue.addLast(eventId);
            if (dedupQueue.size() > MAX_DEDUP_KEYS) {
                String oldest = dedupQueue.pollFirst();
                if (oldest != null) {
                    dedupSet.remove(oldest);
                }
            }
        }
        session.sendMessage(new TextMessage(json));
        if ("ball".equals(type) && seq > lastSentSeq) {
            lastSentSeq = seq;
        }
        return true;
    }
}
