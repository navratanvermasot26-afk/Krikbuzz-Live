package com.krikbuzz.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;

public class PredictionDtos {

    public record CreatePredictionRequest(
            @Min(value = 1, message = "Innings must be 1 or 2")
            @Max(value = 2, message = "Innings must be 1 or 2")
            int innings,

            @Min(value = 1, message = "Over must be between 1 and 20")
            @Max(value = 20, message = "Over must be between 1 and 20")
            int over,

            @NotBlank(message = "Bucket is required")
            @Pattern(regexp = "^(0-5|6-10|11\\+)$", message = "Bucket must be one of: 0-5, 6-10, 11+")
            String bucket
    ) {}

    public record PredictionDto(
            Long id,
            String matchId,
            int matchCycle,
            int innings,
            int over,
            String bucket,
            String status,
            int pointsAwarded,
            Integer actualOverRuns,
            boolean locked,
            Instant createdAt,
            Instant scoredAt
    ) {}

    public record LeaderboardEntry(
            int rank,
            Long userId,
            String name,
            int totalPoints,
            int correctPredictions,
            int partialPredictions,
            int totalPredictions
    ) {}
}
