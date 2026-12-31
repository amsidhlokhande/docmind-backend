package com.amsidh.mvc.dto.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Citation linking a generated answer to a retrieved document chunk.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Source citation referencing a retrieved document chunk")
public class SourceCitation {

    @Schema(description = "Source document identifier", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
    private UUID documentId;

    @Schema(description = "Vector store chunk identifier", example = "9c4c2f2d-2459-4b5e-9682-1bb5d2e3d0a1")
    private String chunkId;

    @Schema(description = "Source document filename", example = "architecture-guide.pdf")
    private String filename;

    @Schema(description = "Bounded excerpt from the cited chunk", example = "PgVector uses HNSW indexes for low-latency vector search...")
    private String snippet;

    @Schema(description = "Similarity score between 0.0 and 1.0", example = "0.89")
    private Double score;
}
