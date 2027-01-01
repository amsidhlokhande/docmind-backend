package com.amsidh.mvc.service.impl;

import com.amsidh.mvc.config.AppProperties;
import com.amsidh.mvc.dto.common.DeleteResponse;
import com.amsidh.mvc.dto.common.PageResponse;
import com.amsidh.mvc.dto.document.DocumentChunkResponse;
import com.amsidh.mvc.dto.document.DocumentMetadataUpdateRequest;
import com.amsidh.mvc.dto.document.DocumentResponse;
import com.amsidh.mvc.dto.document.DocumentSearchRequest;
import com.amsidh.mvc.dto.document.DocumentSearchResultResponse;
import com.amsidh.mvc.dto.document.DocumentUploadResponse;
import com.amsidh.mvc.dto.document.ReindexResponse;
import com.amsidh.mvc.exception.DocMindException;
import com.amsidh.mvc.exception.DocumentProcessingException;
import com.amsidh.mvc.exception.DuplicateDocumentException;
import com.amsidh.mvc.exception.ErrorCode;
import com.amsidh.mvc.exception.ResourceNotFoundException;
import com.amsidh.mvc.exception.VectorStoreOperationException;
import com.amsidh.mvc.entity.DocumentEntity;
import com.amsidh.mvc.entity.DocumentStatus;
import com.amsidh.mvc.repository.DocumentRepository;
import com.amsidh.mvc.service.DocumentService;
import com.amsidh.mvc.util.FileValidationUtil;
import com.amsidh.mvc.util.FileValidationUtil.ValidatedFile;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Default implementation of {@link DocumentService} handling secure parsing, chunking,
 * pgvector indexing, parameterized vector inspection/sync, semantic search, and lifecycle management.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentServiceImpl implements DocumentService {

    public static final int MAX_PAGE_SIZE = 100;
    public static final Set<String> RESERVED_METADATA_KEYS = Set.of(
            "documentId",
            "filename",
            "contentType",
            "fileExtension",
            "chunkIndex",
            "uploadedAt"
    );

    private static final int MAX_METADATA_ENTRIES = 50;
    private static final int MAX_METADATA_KEY_LENGTH = 100;
    private static final int MAX_METADATA_STRING_VALUE_LENGTH = 1000;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;
    private static final int CSV_ROWS_PER_CHUNK = 20;
    private static final int CSV_MAX_CHARS_PER_CHUNK = 1800;

    private static final Pattern SQL_IDENTIFIER_PATTERN = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]*$");
    private static final Pattern METADATA_KEY_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]+$");

    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
            "createdAt", "createdAt",
            "updatedAt", "updatedAt",
            "filename", "filename",
            "fileSize", "fileSize",
            "chunkCount", "chunkCount",
            "status", "status"
    );

    private static final TypeReference<Map<String, Object>> MAP_TYPE_REF = new TypeReference<>() {
    };

    private final DocumentRepository documentRepository;
    private final VectorStore vectorStore;
    private final TokenTextSplitter tokenTextSplitter;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;

    @Value("${spring.ai.vectorstore.pgvector.schema-name:public}")
    private String vectorSchemaName;

    @Value("${spring.ai.vectorstore.pgvector.table-name:vector_store}")
    private String vectorTableName;

    private String qualifiedVectorTable;

    @PostConstruct
    void initVectorTableReference() {
        String schema = validateSqlIdentifier(vectorSchemaName, "spring.ai.vectorstore.pgvector.schema-name");
        String table = validateSqlIdentifier(vectorTableName, "spring.ai.vectorstore.pgvector.table-name");
        this.qualifiedVectorTable = schema + "." + table;
        log.info("DocumentService initialized with validated vector table reference: {}", qualifiedVectorTable);
    }

    @Override
    public DocumentUploadResponse uploadDocument(MultipartFile file, Map<String, Object> customMetadata) {
        ValidatedFile validated = FileValidationUtil.validateFile(file);
        Map<String, Object> sanitizedMetadata = sanitizeCustomMetadata(customMetadata);

        Optional<DocumentEntity> existing = documentRepository.findByChecksumSha256(validated.checksumSha256());
        if (existing.isPresent()) {
            DocumentEntity dup = existing.get();
            throw new DuplicateDocumentException(
                    "Duplicate document detected: '" + validated.sanitizedFilename()
                            + "' matches existing document id=" + dup.getId()
                            + " (filename='" + dup.getFilename() + "')."
            );
        }

        byte[] contentBytes;
        try {
            contentBytes = file.getBytes();
        } catch (IOException ex) {
            throw new DocumentProcessingException("Failed to read uploaded file content.", ex);
        }

        List<Document> parsedDocuments = parseDocument(contentBytes, validated);
        List<Document> splitDocuments = splitIntoChunks(parsedDocuments, validated.sanitizedFilename());

        DocumentEntity entity = DocumentEntity.builder()
                .filename(validated.sanitizedFilename())
                .contentType(validated.contentType())
                .fileExtension(validated.fileExtension())
                .fileSize(validated.fileSize())
                .checksumSha256(validated.checksumSha256())
                .chunkCount(0)
                .status(DocumentStatus.PROCESSING)
                .metadataJson(serializeJson(sanitizedMetadata))
                .build();

        try {
            entity = documentRepository.save(entity);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateDocumentException(
                    "Duplicate document detected while saving '" + validated.sanitizedFilename() + "'."
            );
        }

        Instant uploadedAt = entity.getCreatedAt() != null ? entity.getCreatedAt() : Instant.now();
        List<Document> enrichedChunks = enrichChunks(splitDocuments, entity, uploadedAt, sanitizedMetadata);

        try {
            vectorStore.add(enrichedChunks);
        } catch (RuntimeException ex) {
            log.error("Vector store indexing failed for documentId={}", entity.getId(), ex);
            safeDeleteChunksByDocumentId(entity.getId());
            markEntityFailed(entity, "Failed to generate or persist vector embeddings.");
            throw new VectorStoreOperationException(
                    "Failed to index document embeddings for '" + entity.getFilename() + "' (id=" + entity.getId() + ").",
                    ex
            );
        }

        entity.setChunkCount(enrichedChunks.size());
        entity.setStatus(DocumentStatus.INDEXED);
        entity.setErrorMessage(null);
        entity = documentRepository.save(entity);

        log.info("Indexed document id={}, filename={}, chunks={}",
                entity.getId(), entity.getFilename(), entity.getChunkCount());

        return DocumentUploadResponse.builder()
                .id(entity.getId())
                .filename(entity.getFilename())
                .contentType(entity.getContentType())
                .fileExtension(entity.getFileExtension())
                .fileSize(entity.getFileSize())
                .checksumSha256(entity.getChecksumSha256())
                .chunkCount(entity.getChunkCount())
                .status(entity.getStatus())
                .metadata(sanitizedMetadata)
                .message("Document uploaded and indexed successfully.")
                .createdAt(entity.getCreatedAt())
                .build();
    }

    @Override
    public List<DocumentUploadResponse> uploadDocuments(List<MultipartFile> files) {
        FileValidationUtil.validateBatch(files);
        List<DocumentUploadResponse> responses = new ArrayList<>(files.size());
        for (MultipartFile file : files) {
            responses.add(uploadDocument(file, Collections.emptyMap()));
        }
        return responses;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DocumentResponse> listDocuments(
            int page,
            int size,
            String sortBy,
            String sortDir,
            DocumentStatus status,
            String contentType,
            String search
    ) {
        int safePage = normalizePage(page);
        int safeSize = normalizeSize(size);
        String sortProperty = resolveSortField(sortBy);
        Sort.Direction direction = resolveSortDirection(sortDir);

        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(direction, sortProperty));
        Specification<DocumentEntity> spec = buildDocumentSpecification(status, contentType, search);
        Page<DocumentEntity> resultPage = documentRepository.findAll(spec, pageable);

        List<DocumentResponse> content = resultPage.getContent().stream()
                .map(this::toDocumentResponse)
                .toList();
        return PageResponse.from(resultPage, content);
    }

    @Override
    @Transactional(readOnly = true)
    public DocumentResponse getDocument(UUID documentId) {
        DocumentEntity entity = findDocumentOrThrow(documentId);
        return toDocumentResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DocumentChunkResponse> getDocumentChunks(UUID documentId, int page, int size) {
        if (!documentRepository.existsById(documentId)) {
            throw new ResourceNotFoundException("Document", documentId);
        }
        int safePage = normalizePage(page);
        int safeSize = normalizeSize(size);
        long offset = (long) safePage * safeSize;

        String table = getQualifiedVectorTable();
        String countSql = "SELECT COUNT(*) FROM " + table + " WHERE metadata->>'documentId' = ?";
        String selectSql = "SELECT id::text AS chunk_id, content, metadata::text AS metadata_json "
                + "FROM " + table + " "
                + "WHERE metadata->>'documentId' = ? "
                + "ORDER BY CASE WHEN (metadata->>'chunkIndex') ~ '^[0-9]+$' "
                + "THEN (metadata->>'chunkIndex')::int ELSE 2147483647 END ASC, id ASC "
                + "LIMIT ? OFFSET ?";

        try {
            Long total = jdbcTemplate.queryForObject(countSql, Long.class, documentId.toString());
            long totalElements = total != null ? total : 0L;

            List<DocumentChunkResponse> chunks = jdbcTemplate.query(
                    selectSql,
                    (rs, rowNum) -> {
                        Map<String, Object> metadata = deserializeMap(rs.getString("metadata_json"));
                        return DocumentChunkResponse.builder()
                                .chunkId(rs.getString("chunk_id"))
                                .documentId(documentId)
                                .chunkIndex(extractChunkIndex(metadata))
                                .content(rs.getString("content"))
                                .metadata(metadata)
                                .build();
                    },
                    documentId.toString(),
                    safeSize,
                    offset
            );

            int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
            boolean first = safePage == 0;
            boolean last = totalPages == 0 || safePage >= totalPages - 1;

            return PageResponse.<DocumentChunkResponse>builder()
                    .content(chunks)
                    .page(safePage)
                    .size(safeSize)
                    .totalElements(totalElements)
                    .totalPages(totalPages)
                    .first(first)
                    .last(last)
                    .build();
        } catch (DataAccessException ex) {
            log.error("Failed to query vector chunks for documentId={}", documentId, ex);
            throw new VectorStoreOperationException("Failed to retrieve document chunks from vector store.", ex);
        }
    }

    @Override
    public List<DocumentSearchResultResponse> searchDocuments(DocumentSearchRequest request) {
        if (request == null || !StringUtils.hasText(request.getQuery())) {
            throw new DocMindException(ErrorCode.BAD_REQUEST, "Search query must not be blank.");
        }

        int topK = request.getTopK() != null
                ? request.getTopK()
                : appProperties.getRag().getTopK();
        double similarityThreshold = request.getSimilarityThreshold() != null
                ? request.getSimilarityThreshold()
                : appProperties.getRag().getSimilarityThreshold();

        SearchRequest.Builder builder = SearchRequest.builder()
                .query(request.getQuery().trim())
                .topK(topK)
                .similarityThreshold(similarityThreshold);

        if (request.getDocumentIds() != null && !request.getDocumentIds().isEmpty()) {
            List<Object> idStrings = request.getDocumentIds().stream()
                    .filter(Objects::nonNull)
                    .map(id -> (Object) id.toString())
                    .toList();
            if (!idStrings.isEmpty()) {
                FilterExpressionBuilder fb = new FilterExpressionBuilder();
                if (idStrings.size() == 1) {
                    builder.filterExpression(fb.eq("documentId", idStrings.getFirst()).build());
                } else {
                    builder.filterExpression(fb.in("documentId", idStrings).build());
                }
            }
        }

        List<Document> matches;
        try {
            matches = vectorStore.similaritySearch(builder.build());
        } catch (RuntimeException ex) {
            log.error("Semantic search failed in vector store", ex);
            throw new VectorStoreOperationException("Semantic search failed in vector store.", ex);
        }

        if (matches == null || matches.isEmpty()) {
            return List.of();
        }

        return matches.stream()
                .map(this::toSearchResultResponse)
                .toList();
    }

    @Override
    @Transactional
    public DocumentResponse updateDocumentMetadata(UUID documentId, DocumentMetadataUpdateRequest request) {
        DocumentEntity entity = findDocumentOrThrow(documentId);
        Map<String, Object> existingCustomMetadata = deserializeMap(entity.getMetadataJson());
        Map<String, Object> newCustomMetadata = sanitizeCustomMetadata(request.getMetadata());

        List<String> keysToRemove = existingCustomMetadata.keySet().stream()
                .filter(key -> !RESERVED_METADATA_KEYS.contains(key))
                .filter(key -> !newCustomMetadata.containsKey(key))
                .toList();

        syncVectorStoreMetadata(documentId, keysToRemove, newCustomMetadata);

        entity.setMetadataJson(serializeJson(newCustomMetadata));
        entity = documentRepository.save(entity);
        log.info("Updated custom metadata for documentId={}", documentId);
        return toDocumentResponse(entity);
    }

    @Override
    public ReindexResponse reindexDocument(UUID documentId) {
        DocumentEntity entity = findDocumentOrThrow(documentId);
        List<StoredChunk> existingChunks = fetchAllChunksForDocument(documentId);
        if (existingChunks.isEmpty()) {
            throw new DocMindException(
                    ErrorCode.BAD_REQUEST,
                    "No existing embeddings found to reindex for document id=" + documentId + "."
            );
        }

        int previousChunkCount = existingChunks.size();
        StringBuilder combinedContent = new StringBuilder();
        for (StoredChunk chunk : existingChunks) {
            if (StringUtils.hasText(chunk.content())) {
                if (!combinedContent.isEmpty()) {
                    combinedContent.append("\n\n");
                }
                combinedContent.append(chunk.content().trim());
            }
        }
        if (combinedContent.isEmpty()) {
            throw new DocumentProcessingException(
                    "Existing vector chunks contain no text content to reindex for document id=" + documentId + "."
            );
        }

        List<Document> newSplitDocs = splitIntoChunks(
                List.of(new Document(combinedContent.toString())),
                entity.getFilename()
        );
        Map<String, Object> customMetadata = deserializeMap(entity.getMetadataJson());
        Instant uploadedAt = entity.getCreatedAt() != null ? entity.getCreatedAt() : Instant.now();
        List<Document> enrichedNewChunks = enrichChunks(newSplitDocs, entity, uploadedAt, customMetadata);

        List<String> oldChunkIds = existingChunks.stream().map(StoredChunk::chunkId).toList();
        List<String> newChunkIds = enrichedNewChunks.stream().map(Document::getId).toList();

        // Add new chunks first so existing embeddings remain intact if embedding/indexing fails.
        try {
            vectorStore.add(enrichedNewChunks);
        } catch (RuntimeException ex) {
            log.error("Reindex add phase failed for documentId={}", documentId, ex);
            safeDeleteChunksByIds(newChunkIds);
            throw new VectorStoreOperationException("Failed to create updated embeddings during reindex.", ex);
        }

        try {
            vectorStore.delete(oldChunkIds);
        } catch (RuntimeException ex) {
            log.error("Reindex cleanup of old chunks failed for documentId={}, rolling back new chunks", documentId, ex);
            safeDeleteChunksByIds(newChunkIds);
            throw new VectorStoreOperationException("Failed to replace old embeddings during reindex.", ex);
        }

        entity.setChunkCount(enrichedNewChunks.size());
        entity.setStatus(DocumentStatus.INDEXED);
        entity.setErrorMessage(null);
        entity = documentRepository.save(entity);

        log.info("Reindexed documentId={}: previousChunks={}, newChunks={}",
                documentId, previousChunkCount, enrichedNewChunks.size());

        return ReindexResponse.builder()
                .documentId(documentId)
                .previousChunkCount(previousChunkCount)
                .newChunkCount(enrichedNewChunks.size())
                .status(entity.getStatus())
                .message("Document reindexed successfully.")
                .build();
    }

    @Override
    @Transactional
    public DeleteResponse deleteDocumentEmbeddings(UUID documentId) {
        DocumentEntity entity = findDocumentOrThrow(documentId);
        long removed = deleteVectorRowsByDocumentId(documentId);

        entity.setChunkCount(0);
        documentRepository.save(entity);
        log.info("Deleted {} embeddings for documentId={}", removed, documentId);

        return DeleteResponse.builder()
                .id(documentId)
                .deleted(true)
                .embeddingsRemoved(removed)
                .message("Document embeddings deleted successfully.")
                .build();
    }

    @Override
    @Transactional
    public DeleteResponse deleteDocument(UUID documentId) {
        DocumentEntity entity = findDocumentOrThrow(documentId);
        long removed = deleteVectorRowsByDocumentId(documentId);
        documentRepository.delete(entity);
        log.info("Deleted documentId={} and {} vector embeddings", documentId, removed);

        return DeleteResponse.builder()
                .id(documentId)
                .deleted(true)
                .embeddingsRemoved(removed)
                .message("Document and associated embeddings deleted successfully.")
                .build();
    }

    private List<Document> parseDocument(byte[] bytes, ValidatedFile validated) {
        Resource resource = new NamedByteArrayResource(bytes, validated.sanitizedFilename());
        try {
            List<Document> raw = switch (validated.fileExtension()) {
                case "pdf" -> new PagePdfDocumentReader(resource, PdfDocumentReaderConfig.defaultConfig()).get();
                case "docx" -> new TikaDocumentReader(resource).get();
                case "txt", "md" -> {
                    TextReader reader = new TextReader(resource);
                    reader.setCharset(StandardCharsets.UTF_8);
                    yield reader.get();
                }
                case "csv" -> parseCsvDocuments(bytes, validated.sanitizedFilename());
                default -> throw new DocumentProcessingException(
                        "No parser registered for extension '." + validated.fileExtension() + "'."
                );
            };
            return raw.stream()
                    .filter(doc -> doc != null && StringUtils.hasText(doc.getText()))
                    .toList();
        } catch (DocMindException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("Failed to parse document filename={}, ext={}",
                    validated.sanitizedFilename(), validated.fileExtension(), ex);
            throw new DocumentProcessingException(
                    "Failed to parse document '" + validated.sanitizedFilename() + "'.",
                    ex
            );
        }
    }

    private List<Document> parseCsvDocuments(byte[] bytes, String filename) {
        List<Document> documents = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
            List<String> headers = readNextCsvRecord(reader);
            if (headers == null || headers.isEmpty() || headers.stream().noneMatch(StringUtils::hasText)) {
                throw new DocumentProcessingException("CSV file '" + filename + "' does not contain a valid header row.");
            }
            List<String> normalizedHeaders = new ArrayList<>(headers.size());
            for (int i = 0; i < headers.size(); i++) {
                String h = headers.get(i).trim();
                normalizedHeaders.add(h.isEmpty() ? "column_" + (i + 1) : h);
            }

            String headerLine = "Headers: " + String.join(" | ", normalizedHeaders);
            StringBuilder chunkBuilder = new StringBuilder();
            int rowsInChunk = 0;
            int chunkGroup = 0;

            List<String> row;
            while ((row = readNextCsvRecord(reader)) != null) {
                if (row.stream().noneMatch(StringUtils::hasText)) {
                    continue;
                }
                String formattedRow = formatCsvRow(normalizedHeaders, row);
                if (rowsInChunk > 0 && (rowsInChunk >= CSV_ROWS_PER_CHUNK
                        || chunkBuilder.length() + formattedRow.length() + 1 > CSV_MAX_CHARS_PER_CHUNK)) {
                    documents.add(new Document(chunkBuilder.toString(), Map.of("csvRowGroup", chunkGroup++)));
                    chunkBuilder.setLength(0);
                    rowsInChunk = 0;
                }
                if (chunkBuilder.isEmpty()) {
                    chunkBuilder.append(headerLine);
                }
                chunkBuilder.append('\n').append(formattedRow);
                rowsInChunk++;
            }

            if (rowsInChunk > 0) {
                documents.add(new Document(chunkBuilder.toString(), Map.of("csvRowGroup", chunkGroup)));
            }
        } catch (IOException ex) {
            throw new DocumentProcessingException("Failed to read CSV file '" + filename + "'.", ex);
        }
        return documents;
    }

    /**
     * Parses a single RFC-4180 CSV record supporting quoted fields, escaped quotes, and embedded newlines.
     */
    private List<String> readNextCsvRecord(BufferedReader reader) throws IOException {
        List<String> fields = new ArrayList<>();
        StringBuilder currentField = new StringBuilder();
        boolean inQuotes = false;
        boolean started = false;

        int ch;
        while ((ch = reader.read()) != -1) {
            started = true;
            char c = (char) ch;
            if (inQuotes) {
                if (c == '"') {
                    reader.mark(1);
                    int next = reader.read();
                    if (next == '"') {
                        currentField.append('"');
                    } else {
                        inQuotes = false;
                        if (next != -1) {
                            reader.reset();
                        }
                    }
                } else {
                    currentField.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    fields.add(currentField.toString().trim());
                    currentField.setLength(0);
                } else if (c == '\r') {
                    reader.mark(1);
                    int next = reader.read();
                    if (next != '\n' && next != -1) {
                        reader.reset();
                    }
                    fields.add(currentField.toString().trim());
                    return fields;
                } else if (c == '\n') {
                    fields.add(currentField.toString().trim());
                    return fields;
                } else if (c != '\uFEFF' || !fields.isEmpty() || !currentField.isEmpty()) {
                    currentField.append(c);
                }
            }
        }

        if (!started) {
            return null;
        }
        fields.add(currentField.toString().trim());
        return fields;
    }

    private String formatCsvRow(List<String> headers, List<String> row) {
        int colCount = Math.max(headers.size(), row.size());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < colCount; i++) {
            String header = i < headers.size() ? headers.get(i) : "column_" + (i + 1);
            String value = i < row.size() ? row.get(i) : "";
            if (i > 0) {
                sb.append(" | ");
            }
            sb.append(header).append(": ").append(value);
        }
        return sb.toString();
    }

    private List<Document> splitIntoChunks(List<Document> parsedDocuments, String filename) {
        if (parsedDocuments.isEmpty()) {
            throw new DocumentProcessingException("No extractable text content found in document '" + filename + "'.");
        }
        List<Document> split = tokenTextSplitter.apply(parsedDocuments);
        List<Document> nonBlank = split.stream()
                .filter(doc -> doc != null && StringUtils.hasText(doc.getText()))
                .toList();
        if (nonBlank.isEmpty()) {
            throw new DocumentProcessingException("Document splitting produced no text chunks for '" + filename + "'.");
        }
        return nonBlank;
    }

    private List<Document> enrichChunks(
            List<Document> splitDocuments,
            DocumentEntity entity,
            Instant uploadedAt,
            Map<String, Object> customMetadata
    ) {
        List<Document> enriched = new ArrayList<>(splitDocuments.size());
        String docId = entity.getId().toString();
        String uploadedAtIso = uploadedAt.toString();

        for (int i = 0; i < splitDocuments.size(); i++) {
            Document chunk = splitDocuments.get(i);
            Map<String, Object> metadata = new LinkedHashMap<>();

            // Preserve reader-supplied non-reserved metadata (e.g., page_number, csvRowGroup).
            if (chunk.getMetadata() != null) {
                chunk.getMetadata().forEach((k, v) -> {
                    if (k != null && v != null && !RESERVED_METADATA_KEYS.contains(k)) {
                        metadata.put(k, v);
                    }
                });
            }

            // Apply sanitized user custom metadata (never allowed to override reserved keys).
            customMetadata.forEach((k, v) -> {
                if (!RESERVED_METADATA_KEYS.contains(k)) {
                    metadata.put(k, v);
                }
            });

            // Stamp authoritative system metadata keys.
            metadata.put("documentId", docId);
            metadata.put("filename", entity.getFilename());
            metadata.put("contentType", entity.getContentType());
            metadata.put("fileExtension", entity.getFileExtension());
            metadata.put("chunkIndex", i);
            metadata.put("uploadedAt", uploadedAtIso);

            enriched.add(new Document(chunk.getText(), metadata));
        }
        return enriched;
    }

    private List<StoredChunk> fetchAllChunksForDocument(UUID documentId) {
        String sql = "SELECT id::text AS chunk_id, content "
                + "FROM " + getQualifiedVectorTable() + " "
                + "WHERE metadata->>'documentId' = ? "
                + "ORDER BY CASE WHEN (metadata->>'chunkIndex') ~ '^[0-9]+$' "
                + "THEN (metadata->>'chunkIndex')::int ELSE 2147483647 END ASC, id ASC";
        try {
            return jdbcTemplate.query(
                    sql,
                    (rs, rowNum) -> new StoredChunk(rs.getString("chunk_id"), rs.getString("content")),
                    documentId.toString()
            );
        } catch (DataAccessException ex) {
            log.error("Failed to load existing chunks for reindex documentId={}", documentId, ex);
            throw new VectorStoreOperationException("Failed to read existing embeddings from vector store.", ex);
        }
    }

    private void syncVectorStoreMetadata(
            UUID documentId,
            List<String> keysToRemove,
            Map<String, Object> newCustomMetadata
    ) {
        String table = getQualifiedVectorTable();
        String newMetadataJson = serializeJson(newCustomMetadata);
        try {
            if (keysToRemove.isEmpty()) {
                String sql = "UPDATE " + table
                        + " SET metadata = (COALESCE(metadata::jsonb, '{}'::jsonb) || ?::jsonb) "
                        + "WHERE metadata->>'documentId' = ?";
                jdbcTemplate.update(sql, newMetadataJson, documentId.toString());
            } else {
                String keysToRemoveJson = serializeJson(keysToRemove);
                String sql = "UPDATE " + table
                        + " SET metadata = ("
                        + "(COALESCE(metadata::jsonb, '{}'::jsonb) - ARRAY(SELECT jsonb_array_elements_text(?::jsonb)))"
                        + " || ?::jsonb"
                        + ") WHERE metadata->>'documentId' = ?";
                jdbcTemplate.update(sql, keysToRemoveJson, newMetadataJson, documentId.toString());
            }
        } catch (DataAccessException ex) {
            log.error("Failed to synchronize metadata in vector store for documentId={}", documentId, ex);
            throw new VectorStoreOperationException("Failed to synchronize document metadata in vector store.", ex);
        }
    }

    private long deleteVectorRowsByDocumentId(UUID documentId) {
        String sql = "DELETE FROM " + getQualifiedVectorTable() + " WHERE metadata->>'documentId' = ?";
        try {
            int deleted = jdbcTemplate.update(sql, documentId.toString());
            return Math.max(0, deleted);
        } catch (DataAccessException ex) {
            log.error("Failed to delete vector rows for documentId={}", documentId, ex);
            throw new VectorStoreOperationException("Failed to delete embeddings from vector store.", ex);
        }
    }

    private void safeDeleteChunksByDocumentId(UUID documentId) {
        try {
            deleteVectorRowsByDocumentId(documentId);
        } catch (RuntimeException cleanupEx) {
            log.warn("Best-effort vector cleanup failed for documentId={}", documentId, cleanupEx);
        }
    }

    private void safeDeleteChunksByIds(List<String> chunkIds) {
        if (chunkIds == null || chunkIds.isEmpty()) {
            return;
        }
        try {
            vectorStore.delete(chunkIds);
        } catch (RuntimeException cleanupEx) {
            log.warn("Best-effort rollback of {} vector chunks failed", chunkIds.size(), cleanupEx);
        }
    }

    private void markEntityFailed(DocumentEntity entity, String message) {
        try {
            entity.setStatus(DocumentStatus.FAILED);
            entity.setChunkCount(0);
            entity.setErrorMessage(truncate(message, MAX_ERROR_MESSAGE_LENGTH));
            documentRepository.save(entity);
        } catch (RuntimeException ex) {
            log.warn("Failed to persist FAILED status for documentId={}", entity.getId(), ex);
        }
    }

    private Specification<DocumentEntity> buildDocumentSpecification(
            DocumentStatus status,
            String contentType,
            String search
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (StringUtils.hasText(contentType)) {
                predicates.add(cb.equal(cb.lower(root.get("contentType")), contentType.trim().toLowerCase(Locale.ROOT)));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + escapeLikePattern(search.trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.like(cb.lower(root.get("filename")), pattern, '\\'));
            }
            return predicates.isEmpty() ? cb.conjunction() : cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private String escapeLikePattern(String input) {
        return input.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private Map<String, Object> sanitizeCustomMetadata(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new LinkedHashMap<>();
        }
        if (raw.size() > MAX_METADATA_ENTRIES) {
            throw new DocMindException(
                    ErrorCode.BAD_REQUEST,
                    "Metadata exceeds maximum allowed entry count of " + MAX_METADATA_ENTRIES + "."
            );
        }

        Map<String, Object> sanitized = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            String key = entry.getKey() != null ? entry.getKey().trim() : "";
            if (key.isEmpty() || key.length() > MAX_METADATA_KEY_LENGTH || !METADATA_KEY_PATTERN.matcher(key).matches()) {
                throw new DocMindException(
                        ErrorCode.BAD_REQUEST,
                        "Invalid metadata key '" + key + "'. Keys must match ^[a-zA-Z0-9_.-]+$ and be at most "
                                + MAX_METADATA_KEY_LENGTH + " characters."
                );
            }
            if (RESERVED_METADATA_KEYS.contains(key)) {
                throw new DocMindException(
                        ErrorCode.BAD_REQUEST,
                        "Reserved system metadata key '" + key + "' cannot be set or overwritten."
                );
            }
            Object value = entry.getValue();
            if (value == null) {
                continue;
            }
            sanitized.put(key, sanitizeMetadataValue(key, value));
        }
        return sanitized;
    }

    private Object sanitizeMetadataValue(String key, Object value) {
        if (value instanceof String str) {
            if (str.length() > MAX_METADATA_STRING_VALUE_LENGTH) {
                throw new DocMindException(
                        ErrorCode.BAD_REQUEST,
                        "Metadata value for key '" + key + "' exceeds max length of " + MAX_METADATA_STRING_VALUE_LENGTH + "."
                );
            }
            return str.replace("\0", "");
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof List<?> list) {
            if (list.size() > 50) {
                throw new DocMindException(
                        ErrorCode.BAD_REQUEST,
                        "Metadata list for key '" + key + "' exceeds maximum of 50 elements."
                );
            }
            List<Object> cleanedList = new ArrayList<>(list.size());
            for (Object item : list) {
                if (item instanceof String s) {
                    cleanedList.add(truncate(s.replace("\0", ""), MAX_METADATA_STRING_VALUE_LENGTH));
                } else if (item instanceof Number || item instanceof Boolean) {
                    cleanedList.add(item);
                } else {
                    throw new DocMindException(
                            ErrorCode.BAD_REQUEST,
                            "Unsupported element type in metadata list for key '" + key + "'."
                    );
                }
            }
            return cleanedList;
        }
        throw new DocMindException(
                ErrorCode.BAD_REQUEST,
                "Unsupported metadata value type for key '" + key
                        + "'. Allowed types: string, number, boolean, or simple list."
        );
    }

    private DocumentEntity findDocumentOrThrow(UUID documentId) {
        return documentRepository.findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document", documentId));
    }

    private DocumentResponse toDocumentResponse(DocumentEntity entity) {
        return DocumentResponse.builder()
                .id(entity.getId())
                .filename(entity.getFilename())
                .contentType(entity.getContentType())
                .fileExtension(entity.getFileExtension())
                .fileSize(entity.getFileSize())
                .checksumSha256(entity.getChecksumSha256())
                .chunkCount(entity.getChunkCount())
                .status(entity.getStatus())
                .metadata(deserializeMap(entity.getMetadataJson()))
                .errorMessage(entity.getErrorMessage())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private DocumentSearchResultResponse toSearchResultResponse(Document doc) {
        Map<String, Object> metadata = doc.getMetadata() != null
                ? new LinkedHashMap<>(doc.getMetadata())
                : new LinkedHashMap<>();
        UUID docId = parseUuidSafely(metadata.get("documentId"));
        String filename = metadata.get("filename") instanceof String s ? s : null;
        return DocumentSearchResultResponse.builder()
                .chunkId(doc.getId())
                .documentId(docId)
                .filename(filename)
                .content(doc.getText())
                .score(doc.getScore())
                .metadata(metadata)
                .build();
    }

    private UUID parseUuidSafely(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private Integer extractChunkIndex(Map<String, Object> metadata) {
        Object val = metadata.get("chunkIndex");
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s) {
            try {
                return Integer.parseInt(s);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String serializeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new DocMindException(ErrorCode.BAD_REQUEST, "Failed to serialize metadata as JSON.", ex);
        }
    }

    private Map<String, Object> deserializeMap(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(json, MAP_TYPE_REF);
            return parsed != null ? new LinkedHashMap<>(parsed) : new LinkedHashMap<>();
        } catch (JacksonException ex) {
            log.warn("Failed to deserialize stored metadata JSON; returning empty map");
            return new LinkedHashMap<>();
        }
    }

    private String resolveSortField(String sortBy) {
        String key = StringUtils.hasText(sortBy) ? sortBy.trim() : "createdAt";
        String resolved = ALLOWED_SORT_FIELDS.get(key);
        if (resolved == null) {
            throw new DocMindException(
                    ErrorCode.BAD_REQUEST,
                    "Unsupported sort field '" + key + "'. Allowed fields: "
                            + String.join(", ", ALLOWED_SORT_FIELDS.keySet().stream().sorted().toList())
            );
        }
        return resolved;
    }

    private Sort.Direction resolveSortDirection(String sortDir) {
        if (!StringUtils.hasText(sortDir)) {
            return Sort.Direction.DESC;
        }
        return switch (sortDir.trim().toLowerCase(Locale.ROOT)) {
            case "asc" -> Sort.Direction.ASC;
            case "desc" -> Sort.Direction.DESC;
            default -> throw new DocMindException(
                    ErrorCode.BAD_REQUEST,
                    "Unsupported sort direction '" + sortDir + "'. Allowed values: asc, desc."
            );
        };
    }

    private int normalizePage(int page) {
        if (page < 0) {
            throw new DocMindException(ErrorCode.BAD_REQUEST, "Page index must not be negative.");
        }
        return page;
    }

    private int normalizeSize(int size) {
        if (size < 1) {
            throw new DocMindException(ErrorCode.BAD_REQUEST, "Page size must be at least 1.");
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private String getQualifiedVectorTable() {
        if (this.qualifiedVectorTable == null) {
            initVectorTableReference();
        }
        return this.qualifiedVectorTable;
    }

    private static String validateSqlIdentifier(String identifier, String propertyName) {
        if (!StringUtils.hasText(identifier) || !SQL_IDENTIFIER_PATTERN.matcher(identifier.trim()).matches()) {
            throw new IllegalArgumentException(
                    "Invalid SQL identifier configured for " + propertyName + ": '" + identifier + "'."
            );
        }
        return identifier.trim();
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private record StoredChunk(String chunkId, String content) {
    }

    private static final class NamedByteArrayResource extends ByteArrayResource {
        private final String filename;

        NamedByteArrayResource(byte[] byteArray, String filename) {
            super(byteArray);
            this.filename = filename;
        }

        @Override
        public String getFilename() {
            return this.filename;
        }
    }
}
