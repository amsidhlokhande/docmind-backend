package com.amsidh.mvc.dto.document;

import com.amsidh.mvc.entity.DocumentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Result payload returned after reindexing a document's vector embeddings.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Result of re-chunking and re-embedding a document")
public class ReindexResponse {

    @Schema(description = "Identifier of the reindexed document", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
    private UUID documentId;

    @Schema(description = "Chunk count prior to reindexing", example = "18")
    private int previousChunkCount;

    @Schema(description = "Chunk count after reindexing", example = "20")
    private int newChunkCount;

    @Schema(description = "Resulting document status", example = "INDEXED")
    private DocumentStatus status;

    @Schema(description = "Human-readable reindexing summary", example = "Document reindexed successfully.")
    private String message;
}
