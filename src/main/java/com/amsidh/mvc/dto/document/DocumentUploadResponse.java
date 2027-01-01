package com.amsidh.mvc.dto.document;

import com.amsidh.mvc.entity.DocumentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Response payload returned after uploading and indexing a document.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Result of uploading and indexing a document")
public class DocumentUploadResponse {

    @Schema(description = "Unique document identifier", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
    private UUID id;

    @Schema(description = "Sanitized original filename", example = "architecture-guide.pdf")
    private String filename;

    @Schema(description = "Detected MIME content type", example = "application/pdf")
    private String contentType;

    @Schema(description = "Lowercase file extension without leading dot", example = "pdf")
    private String fileExtension;

    @Schema(description = "File size in bytes", example = "245760")
    private Long fileSize;

    @Schema(description = "SHA-256 hex digest of the file content", example = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
    private String checksumSha256;

    @Schema(description = "Number of vector chunks indexed", example = "18")
    private Integer chunkCount;

    @Schema(description = "Document indexing status", example = "INDEXED")
    private DocumentStatus status;

    @Schema(description = "Custom metadata key-value pairs stored with the document")
    private Map<String, Object> metadata;

    @Schema(description = "Human-readable upload outcome message", example = "Document uploaded and indexed successfully.")
    private String message;

    @Schema(description = "Upload timestamp (UTC)", example = "2026-12-31T22:00:00Z")
    private Instant createdAt;
}
