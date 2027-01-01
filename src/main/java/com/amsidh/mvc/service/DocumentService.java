package com.amsidh.mvc.service;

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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Service contract for document ingestion, chunk inspection, semantic search, metadata sync,
 * reindexing, and deletion across PostgreSQL and pgvector.
 */
public interface DocumentService {

    /**
     * Validates, deduplicates, parses, chunks, embeds, and persists a single uploaded document.
     */
    DocumentUploadResponse uploadDocument(MultipartFile file, Map<String, Object> customMetadata);

    /**
     * Validates and ingests a batch of uploaded documents (up to {@code FileValidationUtil.MAX_BATCH_FILES}).
     */
    List<DocumentUploadResponse> uploadDocuments(List<MultipartFile> files);

    /**
     * Returns a paginated, safely sorted, and optionally filtered listing of tracked documents.
     */
    PageResponse<DocumentResponse> listDocuments(
            int page,
            int size,
            String sortBy,
            String sortDir,
            DocumentStatus status,
            String contentType,
            String search
    );

    /**
     * Retrieves metadata for a single document by ID.
     */
    DocumentResponse getDocument(UUID documentId);

    /**
     * Lists paginated text chunks and metadata stored in the vector store for a document.
     */
    PageResponse<DocumentChunkResponse> getDocumentChunks(UUID documentId, int page, int size);

    /**
     * Executes semantic similarity search over indexed document embeddings.
     */
    List<DocumentSearchResultResponse> searchDocuments(DocumentSearchRequest request);

    /**
     * Replaces user-defined custom metadata on the document entity and synchronizes it into pgvector.
     */
    DocumentResponse updateDocumentMetadata(UUID documentId, DocumentMetadataUpdateRequest request);

    /**
     * Re-chunks and re-embeds an existing document from its stored chunk contents.
     */
    ReindexResponse reindexDocument(UUID documentId);

    /**
     * Removes all vector embeddings for a document while retaining its database metadata record.
     */
    DeleteResponse deleteDocumentEmbeddings(UUID documentId);

    /**
     * Atomically removes both vector embeddings and the document record.
     */
    DeleteResponse deleteDocument(UUID documentId);
}
