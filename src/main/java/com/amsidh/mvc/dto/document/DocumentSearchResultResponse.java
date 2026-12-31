package com.amsidh.mvc.dto.document;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.UUID;

/**
 * Semantic search match returned from the vector store.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Single semantic similarity search result")
public class DocumentSearchResultResponse {

    @Schema(description = "Vector store chunk identifier", example = "9c4c2f2d-2459-4b5e-9682-1bb5d2e3d0a1")
    private String chunkId;

    @Schema(description = "Owning document identifier", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
    private UUID documentId;

    @Schema(description = "Source document filename", example = "architecture-guide.pdf")
    private String filename;

    @Schema(description = "Matching chunk text content", example = "PgVector uses HNSW indexes for fast approximate nearest-neighbor search.")
    private String content;

    @Schema(description = "Similarity score between 0.0 and 1.0", example = "0.87")
    private Double score;

    @Schema(description = "Metadata stored with the matching chunk")
    private Map<String, Object> metadata;
}
