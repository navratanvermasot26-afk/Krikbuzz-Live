package com.krikbuzz.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public class ChatDtos {

    public record SendChatRequest(
            @NotBlank(message = "Message text is required")
            @Size(max = 400, message = "Message must be at most 400 characters")
            String text
    ) {}

    public record ChatMessageDto(
            Long id,
            String matchId,
            Long userId,
            String userName,
            String text,
            Instant createdAt
    ) {}
}
