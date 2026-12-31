package com.amsidh.mvc.dto.document;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Request payload for updating custom metadata on a document and its indexed chunks.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request to update custom metadata entries on a document")
public class DocumentMetadataUpdateRequest {

    @NotNull(message = "metadata must not be null")
    @Size(max = 50, message = "metadata must not contain more than 50 entries")
    @Schema(
            description = "Custom metadata key-value pairs (max 50 entries). Reserved system keys cannot be overwritten.",
            example = "{\"department\":\"engineering\",\"classification\":\"internal\"}",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    private Map<String, Object> metadata;
}
