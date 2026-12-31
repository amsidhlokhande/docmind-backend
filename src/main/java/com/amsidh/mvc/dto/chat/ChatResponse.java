package com.amsidh.mvc.dto.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response payload returned from non-streaming chat endpoints.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Assistant chat response with optional source citations")
public class ChatResponse {

    @Schema(description = "Conversation identifier", example = "11111111-2222-3333-4444-555555555555")
    private UUID conversationId;

    @Schema(description = "Persisted assistant message identifier", example = "7f8e9d0c-1a2b-3c4d-5e6f-708192a3b4c5")
    private UUID messageId;

    @Schema(description = "Generated assistant answer", example = "DocMind uses PostgreSQL with pgvector HNSW indexes for semantic retrieval.")
    private String answer;

    @Schema(description = "LLM model identifier used for generation", example = "gpt-4o-mini")
    private String model;

    @Schema(description = "Source citations supporting the answer (empty for direct chat)")
    private List<SourceCitation> sources;

    @Schema(description = "UTC timestamp when the response was produced", example = "2026-12-31T22:05:00Z")
    private Instant timestamp;
}
