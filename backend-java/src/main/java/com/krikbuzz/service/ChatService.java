package com.krikbuzz.service;

import com.krikbuzz.dto.ChatDtos.ChatMessageDto;
import com.krikbuzz.dto.ChatDtos.SendChatRequest;
import com.krikbuzz.entity.ChatMessage;
import com.krikbuzz.exception.ApiException;
import com.krikbuzz.repository.ChatMessageRepository;
import com.krikbuzz.repository.CricketMatchRepository;
import com.krikbuzz.security.AuthenticatedUser;
import com.krikbuzz.websocket.EventBroadcaster;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ChatService {

    private static final int MAX_MESSAGES_PER_WINDOW = 5;
    private static final long WINDOW_MS = 10_000L;

    private final ConcurrentHashMap<Long, Deque<Long>> rateWindows = new ConcurrentHashMap<>();

    private final ChatMessageRepository chatMessageRepository;
    private final CricketMatchRepository matchRepository;
    private final AiBridgeService aiBridgeService;
    private final EventBroadcaster eventBroadcaster;

    public ChatService(
            ChatMessageRepository chatMessageRepository,
            CricketMatchRepository matchRepository,
            AiBridgeService aiBridgeService,
            EventBroadcaster eventBroadcaster) {
        this.chatMessageRepository = chatMessageRepository;
        this.matchRepository = matchRepository;
        this.aiBridgeService = aiBridgeService;
        this.eventBroadcaster = eventBroadcaster;
    }

    public List<ChatMessageDto> getRecentMessages(String matchId) {
        if (!matchRepository.existsById(matchId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Match not found");
        }
        List<ChatMessage> list = new ArrayList<>(chatMessageRepository.findTop50ByMatchIdOrderByIdDesc(matchId));
        Collections.reverse(list);
        return list.stream().map(this::toDto).toList();
    }

    public ChatMessageDto postMessage(String matchId, AuthenticatedUser user, SendChatRequest req) {
        if (!matchRepository.existsById(matchId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Match not found");
        }

        enforceRateLimit(user.id());

        String cleanedText = req.text().trim();
        if (cleanedText.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Message cannot be empty.");
        }

        AiBridgeService.ModerationResult moderation = aiBridgeService.moderateChat(user.name(), cleanedText);
        if (!moderation.allowed()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, moderation.reason());
        }

        ChatMessage saved = saveMessage(matchId, user, cleanedText);
        ChatMessageDto dto = toDto(saved);

        Map<String, Object> wsEvent = new LinkedHashMap<>();
        wsEvent.put("type", "chat");
        wsEvent.put("id", dto.id());
        wsEvent.put("matchId", dto.matchId());
        wsEvent.put("userId", dto.userId());
        wsEvent.put("userName", dto.userName());
        wsEvent.put("text", dto.text());
        wsEvent.put("createdAt", dto.createdAt());

        eventBroadcaster.publish(matchId, "chat", dto.id(), "chat:" + matchId + ":" + dto.id(), wsEvent);
        return dto;
    }

    @Transactional
    protected ChatMessage saveMessage(String matchId, AuthenticatedUser user, String text) {
        ChatMessage msg = new ChatMessage();
        msg.setMatchId(matchId);
        msg.setUserId(user.id());
        msg.setUserName(user.name());
        msg.setText(text);
        msg.setCreatedAt(Instant.now());
        return chatMessageRepository.save(msg);
    }

    private void enforceRateLimit(Long userId) {
        long now = System.currentTimeMillis();
        Deque<Long> timestamps = rateWindows.computeIfAbsent(userId, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() >= WINDOW_MS) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= MAX_MESSAGES_PER_WINDOW) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                        "Rate limit exceeded: maximum 5 messages per 10 seconds.");
            }
            timestamps.addLast(now);
        }
    }

    private ChatMessageDto toDto(ChatMessage msg) {
        return new ChatMessageDto(
                msg.getId(),
                msg.getMatchId(),
                msg.getUserId(),
                msg.getUserName(),
                msg.getText(),
                msg.getCreatedAt()
        );
    }
}
