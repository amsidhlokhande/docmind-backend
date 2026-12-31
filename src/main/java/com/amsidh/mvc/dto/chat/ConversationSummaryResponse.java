package com.amsidh.mvc.dto.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Summary item representing a conversation in paginated listings.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Summary of a persisted conversation")
public class ConversationSummaryResponse {

    @Schema(description = "Conversation identifier", example = "11111111-2222-3333-4444-555555555555")
    private UUID conversationId;

    @Schema(description = "Preview derived from the first user message", example = "Summarize the key architecture decisions...")
    private String titlePreview;

    @Schema(description = "Total number of messages in the conversation", example = "6")
    private long messageCount;

    @Schema(description = "Timestamp of the most recent message (UTC)", example = "2026-12-31T22:10:00Z")
    private Instant lastMessageAt;
}
