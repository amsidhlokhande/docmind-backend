package com.amsidh.mvc.dto.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;
import java.util.UUID;

/**
 * Request payload for RAG Q&A, streaming RAG, and direct LLM chat endpoints.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Chat request payload")
public class ChatRequest {

    @NotBlank(message = "Message must not be blank")
    @Size(max = 4000, message = "Message must not exceed 4000 characters")
    @Schema(description = "User question or message", example = "Summarize the key architecture decisions in the guide.", requiredMode = Schema.RequiredMode.REQUIRED)
    private String message;

    @Schema(description = "Existing conversation ID to continue; a new UUID is generated when omitted", example = "11111111-2222-3333-4444-555555555555")
    private UUID conversationId;

    @Size(max = 50, message = "documentIds must not contain more than 50 IDs")
    @Schema(description = "Optional set of document IDs to restrict RAG retrieval")
    private Set<UUID> documentIds;

    @Min(value = 1, message = "topK must be at least 1")
    @Max(value = 20, message = "topK must not exceed 20")
    @Schema(description = "Optional override for maximum number of retrieved chunks (1-20)", example = "5")
    private Integer topK;

    @DecimalMin(value = "0.0", message = "similarityThreshold must be at least 0.0")
    @DecimalMax(value = "1.0", message = "similarityThreshold must not exceed 1.0")
    @Schema(description = "Optional override for minimum similarity score threshold (0.0-1.0)", example = "0.3")
    private Double similarityThreshold;

    @Size(max = 2000, message = "systemPrompt must not exceed 2000 characters")
    @Schema(description = "Optional additional style or formatting preference appended safely after core grounding instructions", example = "Respond using concise bullet points.")
    private String systemPrompt;
}
