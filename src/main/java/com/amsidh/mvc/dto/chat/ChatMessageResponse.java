package com.amsidh.mvc.dto.chat;

import com.amsidh.mvc.entity.ChatRole;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Single persisted message returned when inspecting conversation history.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Persisted chat message")
public class ChatMessageResponse {

    @Schema(description = "Message identifier", example = "7f8e9d0c-1a2b-3c4d-5e6f-708192a3b4c5")
    private UUID id;

    @Schema(description = "Owning conversation identifier", example = "11111111-2222-3333-4444-555555555555")
    private UUID conversationId;

    @Schema(description = "Speaker role", example = "ASSISTANT")
    private ChatRole role;

    @Schema(description = "Message content", example = "DocMind uses PostgreSQL with pgvector HNSW indexes.")
    private String content;

    @Schema(description = "Source citations attached to assistant RAG responses")
    private List<SourceCitation> sources;

    @Schema(description = "LLM model identifier for assistant messages", example = "gpt-4o-mini")
    private String model;

    @Schema(description = "UTC timestamp when the message was persisted", example = "2026-12-31T22:05:00Z")
    private Instant createdAt;
}
