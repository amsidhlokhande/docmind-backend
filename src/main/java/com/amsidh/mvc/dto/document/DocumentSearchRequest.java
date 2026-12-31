package com.amsidh.mvc.dto.document;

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
 * Request payload for semantic vector similarity search over indexed documents.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Semantic similarity search request")
public class DocumentSearchRequest {

    @NotBlank(message = "Search query must not be blank")
    @Size(max = 2000, message = "Search query must not exceed 2000 characters")
    @Schema(description = "Natural language search query", example = "How does pgvector indexing work?", requiredMode = Schema.RequiredMode.REQUIRED)
    private String query;

    @Min(value = 1, message = "topK must be at least 1")
    @Max(value = 50, message = "topK must not exceed 50")
    @Schema(description = "Maximum number of matching chunks to return (1-50)", example = "5")
    private Integer topK;

    @DecimalMin(value = "0.0", message = "similarityThreshold must be at least 0.0")
    @DecimalMax(value = "1.0", message = "similarityThreshold must not exceed 1.0")
    @Schema(description = "Minimum cosine similarity score threshold (0.0-1.0)", example = "0.5")
    private Double similarityThreshold;

    @Size(max = 50, message = "documentIds must not contain more than 50 IDs")
    @Schema(description = "Optional set of document IDs to restrict search scope")
    private Set<UUID> documentIds;
}
