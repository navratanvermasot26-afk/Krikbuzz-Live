package com.krikbuzz.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public class AskDtos {

    public record AskRequest(
            @NotBlank(message = "Question is required")
            @Size(max = 500, message = "Question must be at most 500 characters")
            String question
    ) {}

    public record AskResponse(
            String answer,
            String source
    ) {}

    public record InningsSummaryResponse(
            String summary,
            List<String> highlights,
            String source
    ) {}
}
