package com.amsidh.mvc.controller;

import com.amsidh.mvc.dto.common.ApiResponse;
import com.amsidh.mvc.dto.common.DeleteResponse;
import com.amsidh.mvc.dto.common.PageResponse;
import com.amsidh.mvc.dto.document.DocumentChunkResponse;
import com.amsidh.mvc.dto.document.DocumentMetadataUpdateRequest;
import com.amsidh.mvc.dto.document.DocumentResponse;
import com.amsidh.mvc.dto.document.DocumentSearchRequest;
import com.amsidh.mvc.dto.document.DocumentSearchResultResponse;
import com.amsidh.mvc.dto.document.DocumentUploadResponse;
import com.amsidh.mvc.dto.document.ReindexResponse;
import com.amsidh.mvc.entity.DocumentStatus;
import com.amsidh.mvc.exception.DocMindException;
import com.amsidh.mvc.exception.ErrorCode;
import com.amsidh.mvc.service.DocumentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * REST controller for uploading, inspecting, searching, reindexing, and deleting RAG documents.
 * Every endpoint wraps its payload in the unified {@link ApiResponse} envelope.
 */
@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/documents")
@Tag(
        name = "Document Management",
        description = "Upload, parse, search, reindex, and manage RAG documents and their vector embeddings"
)
public class DocumentController {

    private static final TypeReference<Map<String, Object>> METADATA_MAP_TYPE = new TypeReference<>() {
    };

    private final DocumentService documentService;
    private final ObjectMapper objectMapper;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Upload and index a document",
            description = "Validates file extension, filename safety, size (max 25 MB), and content magic bytes via Apache Tika, "
                    + "checks SHA-256 duplicates, parses content (PDF, DOCX, TXT, MD, CSV), splits into token chunks, "
                    + "and indexes embeddings into pgvector."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Document uploaded and indexed successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid file, filename, or metadata JSON",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Duplicate document detected by SHA-256 checksum",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "413", description = "File size exceeds maximum limit (25 MB)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "415", description = "Unsupported file type or mismatched content type",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Document parsing or internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store or embedding service failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<DocumentUploadResponse>> uploadDocument(
            @Parameter(description = "Document file to ingest (pdf, docx, txt, md, csv; max 25 MB)", required = true)
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "Optional custom metadata as a JSON object string", example = "{\"department\":\"engineering\",\"year\":2026}")
            @RequestParam(value = "metadata", required = false) String metadataJson
    ) {
        Map<String, Object> customMetadata = parseMetadataJson(metadataJson);
        DocumentUploadResponse response = documentService.uploadDocument(file, customMetadata);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(response, "Document uploaded and indexed successfully."));
    }

    @PostMapping(value = "/batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Upload and index multiple documents",
            description = "Batch-ingests up to 10 documents sequentially. Each file undergoes full security validation, "
                    + "duplicate detection, parsing, chunking, and pgvector indexing. Fails fast on the first invalid or failing file."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "All documents uploaded and indexed successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid batch size or file",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Duplicate document detected",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "413", description = "A file exceeds maximum limit (25 MB)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "415", description = "Unsupported or spoofed file type",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Document parsing or internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store or embedding service failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<List<DocumentUploadResponse>>> uploadDocumentsBatch(
            @Parameter(description = "Documents to ingest (max 10 files)", required = true)
            @RequestPart("files") List<MultipartFile> files
    ) {
        List<DocumentUploadResponse> responses = documentService.uploadDocuments(files);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(responses, "Documents uploaded and indexed successfully."));
    }

    @GetMapping
    @Operation(
            summary = "List documents",
            description = "Returns a paginated list of tracked documents with safe sort allowlisting and optional status, "
                    + "content type, and case-insensitive filename search filters."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Documents retrieved successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid pagination, sort, or filter parameters",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<PageResponse<DocumentResponse>>> listDocuments(
            @Parameter(description = "Zero-based page index", example = "0")
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size (1 to 100)", example = "20")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(description = "Sort field (createdAt, updatedAt, filename, fileSize, chunkCount, status)", example = "createdAt")
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @Parameter(description = "Sort direction (asc or desc)", example = "desc")
            @RequestParam(defaultValue = "desc") String sortDir,
            @Parameter(description = "Optional document status filter")
            @RequestParam(required = false) DocumentStatus status,
            @Parameter(description = "Optional MIME content type filter", example = "application/pdf")
            @RequestParam(required = false) String contentType,
            @Parameter(description = "Optional case-insensitive filename search term", example = "architecture")
            @RequestParam(required = false) String search
    ) {
        PageResponse<DocumentResponse> result =
                documentService.listDocuments(page, size, sortBy, sortDir, status, contentType, search);
        return ResponseEntity.ok(ApiResponse.ok(result, "Documents retrieved successfully."));
    }

    @GetMapping("/{documentId}")
    @Operation(
            summary = "Get document details",
            description = "Retrieves metadata, status, checksum, and chunk count for a specific document."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Document found"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid UUID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Document not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<DocumentResponse>> getDocument(
            @Parameter(description = "Document UUID", required = true)
            @PathVariable UUID documentId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(documentService.getDocument(documentId), "Document retrieved successfully."));
    }

    @GetMapping("/{documentId}/chunks")
    @Operation(
            summary = "List document chunks",
            description = "Inspects paginated text chunks and associated JSON metadata stored in pgvector for a document."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Chunks retrieved successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid UUID or pagination parameters",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Document not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store query failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<PageResponse<DocumentChunkResponse>>> getDocumentChunks(
            @Parameter(description = "Document UUID", required = true)
            @PathVariable UUID documentId,
            @Parameter(description = "Zero-based page index", example = "0")
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size (1 to 100)", example = "20")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        PageResponse<DocumentChunkResponse> result = documentService.getDocumentChunks(documentId, page, size);
        return ResponseEntity.ok(ApiResponse.ok(result, "Document chunks retrieved successfully."));
    }

    @PostMapping("/search")
    @Operation(
            summary = "Semantic search across documents",
            description = "Performs vector similarity search against pgvector embeddings with configurable topK, "
                    + "similarity threshold, and optional document ID allowlist filter."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Search completed successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid search request payload",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Internal server error",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store search failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<List<DocumentSearchResultResponse>>> searchDocuments(
            @Valid @RequestBody DocumentSearchRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(documentService.searchDocuments(request), "Semantic search completed successfully."));
    }

    @PatchMapping("/{documentId}/metadata")
    @Operation(
            summary = "Update document custom metadata",
            description = "Replaces user-defined custom metadata on the document entity and synchronizes metadata in pgvector. "
                    + "Reserved system keys (documentId, filename, contentType, fileExtension, chunkIndex, uploadedAt) cannot be overwritten."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Metadata updated and synchronized"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid metadata payload or reserved key attempted",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Document not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store metadata sync failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<DocumentResponse>> updateDocumentMetadata(
            @Parameter(description = "Document UUID", required = true)
            @PathVariable UUID documentId,
            @Valid @RequestBody DocumentMetadataUpdateRequest request
    ) {
        DocumentResponse response = documentService.updateDocumentMetadata(documentId, request);
        return ResponseEntity.ok(ApiResponse.ok(response, "Document metadata updated successfully."));
    }

    @PostMapping("/{documentId}/reindex")
    @Operation(
            summary = "Reindex document embeddings",
            description = "Re-reads existing chunk text from pgvector, re-splits using current chunking configuration, "
                    + "generates fresh embeddings, swaps old chunks out safely, and updates chunkCount."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Document reindexed successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "No existing embeddings found to reindex",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Document not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Document processing failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store or embedding service failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<ReindexResponse>> reindexDocument(
            @Parameter(description = "Document UUID", required = true)
            @PathVariable UUID documentId
    ) {
        ReindexResponse response = documentService.reindexDocument(documentId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Document reindexed successfully."));
    }

    @DeleteMapping("/{documentId}/embeddings")
    @Operation(
            summary = "Delete document embeddings only",
            description = "Removes all pgvector embeddings associated with the document while retaining the document metadata record (resets chunkCount to 0)."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Embeddings deleted successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid UUID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Document not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store deletion failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<DeleteResponse>> deleteDocumentEmbeddings(
            @Parameter(description = "Document UUID", required = true)
            @PathVariable UUID documentId
    ) {
        DeleteResponse response = documentService.deleteDocumentEmbeddings(documentId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Document embeddings deleted successfully."));
    }

    @DeleteMapping("/{documentId}")
    @Operation(
            summary = "Delete document and embeddings",
            description = "Atomically deletes all associated pgvector embeddings and the document record from PostgreSQL."
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Document and embeddings deleted successfully"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid UUID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Document not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "Vector store deletion failure",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<ApiResponse<DeleteResponse>> deleteDocument(
            @Parameter(description = "Document UUID", required = true)
            @PathVariable UUID documentId
    ) {
        DeleteResponse response = documentService.deleteDocument(documentId);
        return ResponseEntity.ok(ApiResponse.ok(response, "Document deleted successfully."));
    }

    private Map<String, Object> parseMetadataJson(String metadataJson) {
        if (!StringUtils.hasText(metadataJson)) {
            return Collections.emptyMap();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(metadataJson, METADATA_MAP_TYPE);
            return parsed != null ? parsed : Collections.emptyMap();
        } catch (JacksonException ex) {
            throw new DocMindException(ErrorCode.BAD_REQUEST, "Invalid JSON format for 'metadata' parameter.", ex);
        }
    }
}
