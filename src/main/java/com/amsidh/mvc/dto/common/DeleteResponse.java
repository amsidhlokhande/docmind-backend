package com.amsidh.mvc.dto.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Response payload returned for delete operations.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Result of a delete operation")
public class DeleteResponse {

    @Schema(description = "Identifier of the deleted resource", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
    private UUID id;

    @Schema(description = "Whether the deletion succeeded", example = "true")
    private boolean deleted;

    @Schema(description = "Human-readable outcome message", example = "Document and associated embeddings deleted successfully.")
    private String message;

    @Schema(description = "Number of vector embeddings removed, when applicable", example = "12")
    private Long embeddingsRemoved;
}
