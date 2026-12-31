package com.amsidh.mvc.dto.document;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.UUID;

/**
 * Represents a single indexed text chunk stored in PgVector.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Indexed text chunk stored in the vector database")
public class DocumentChunkResponse {

    @Schema(description = "Vector store chunk identifier", example = "9c4c2f2d-2459-4b5e-9682-1bb5d2e3d0a1")
    private String chunkId;

    @Schema(description = "Owning document identifier", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
    private UUID documentId;

    @Schema(description = "Zero-based ordinal index of the chunk within the document", example = "0")
    private Integer chunkIndex;

    @Schema(description = "Chunk text content", example = "Spring AI simplifies building Retrieval-Augmented Generation backends.")
    private String content;

    @Schema(description = "Chunk metadata stored alongside the embedding")
    private Map<String, Object> metadata;
}
