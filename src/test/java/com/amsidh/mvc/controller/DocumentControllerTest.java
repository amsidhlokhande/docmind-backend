package com.amsidh.mvc.controller;

import com.amsidh.mvc.dto.common.DeleteResponse;
import com.amsidh.mvc.dto.common.PageResponse;
import com.amsidh.mvc.dto.document.DocumentChunkResponse;
import com.amsidh.mvc.dto.document.DocumentMetadataUpdateRequest;
import com.amsidh.mvc.dto.document.DocumentResponse;
import com.amsidh.mvc.dto.document.DocumentSearchRequest;
import com.amsidh.mvc.dto.document.DocumentSearchResultResponse;
import com.amsidh.mvc.dto.document.DocumentUploadResponse;
import com.amsidh.mvc.dto.document.ReindexResponse;
import com.amsidh.mvc.exception.ResourceNotFoundException;
import com.amsidh.mvc.entity.DocumentStatus;
import com.amsidh.mvc.service.DocumentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
class DocumentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DocumentService documentService;

    @Test
    @DisplayName("POST /documents uploads single PDF and returns 201")
    void uploadSinglePdf() throws Exception {
        UUID docId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.pdf", "application/pdf", "%PDF-1.4\nbody".getBytes(StandardCharsets.US_ASCII));

        DocumentUploadResponse response = DocumentUploadResponse.builder()
                .id(docId)
                .filename("guide.pdf")
                .contentType("application/pdf")
                .fileExtension("pdf")
                .fileSize(13L)
                .checksumSha256("a".repeat(64))
                .chunkCount(4)
                .status(DocumentStatus.INDEXED)
                .metadata(Map.of("team", "platform"))
                .message("Document uploaded and indexed")
                .createdAt(Instant.now())
                .build();

        when(documentService.uploadDocument(any(), eq(Map.of("team", "platform")))).thenReturn(response);

        mockMvc.perform(multipart("/documents")
                        .file(file)
                        .param("metadata", "{\"team\":\"platform\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value("/documents"))
                .andExpect(jsonPath("$.traceId").exists())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.data.id").value(docId.toString()))
                .andExpect(jsonPath("$.data.filename").value("guide.pdf"))
                .andExpect(jsonPath("$.data.status").value("INDEXED"))
                .andExpect(jsonPath("$.data.chunkCount").value(4));
    }

    @Test
    @DisplayName("POST /documents with malformed metadata JSON returns 400")
    void uploadWithInvalidMetadataJson() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.pdf", "application/pdf", "%PDF-1.4\nbody".getBytes(StandardCharsets.US_ASCII));

        mockMvc.perform(multipart("/documents")
                        .file(file)
                        .param("metadata", "{not-valid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("BAD_REQUEST"));
    }

    @Test
    @DisplayName("POST /documents/batch uploads multiple files and returns 201")
    void uploadBatch() throws Exception {
        MockMultipartFile file1 = new MockMultipartFile(
                "files", "one.txt", "text/plain", "first".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile file2 = new MockMultipartFile(
                "files", "two.md", "text/markdown", "# second".getBytes(StandardCharsets.UTF_8));

        DocumentUploadResponse r1 = DocumentUploadResponse.builder()
                .id(UUID.randomUUID()).filename("one.txt").status(DocumentStatus.INDEXED).chunkCount(1).build();
        DocumentUploadResponse r2 = DocumentUploadResponse.builder()
                .id(UUID.randomUUID()).filename("two.md").status(DocumentStatus.INDEXED).chunkCount(1).build();

        when(documentService.uploadDocuments(anyList())).thenReturn(List.of(r1, r2));

        mockMvc.perform(multipart("/documents/batch")
                        .file(file1)
                        .file(file2))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].filename").value("one.txt"))
                .andExpect(jsonPath("$.data[1].filename").value("two.md"));
    }

    @Test
    @DisplayName("GET /documents returns paginated document list")
    void listDocuments() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentResponse item = DocumentResponse.builder()
                .id(docId)
                .filename("spec.pdf")
                .contentType("application/pdf")
                .status(DocumentStatus.INDEXED)
                .chunkCount(12)
                .build();

        PageResponse<DocumentResponse> pageResponse = PageResponse.<DocumentResponse>builder()
                .content(List.of(item))
                .page(0)
                .size(10)
                .totalElements(1)
                .totalPages(1)
                .first(true)
                .last(true)
                .build();

        when(documentService.listDocuments(0, 10, "filename", "asc", DocumentStatus.INDEXED, null, "spec"))
                .thenReturn(pageResponse);

        mockMvc.perform(get("/documents")
                        .param("page", "0")
                        .param("size", "10")
                        .param("sortBy", "filename")
                        .param("sortDir", "asc")
                        .param("status", "INDEXED")
                        .param("search", "spec"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].id").value(docId.toString()))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.first").value(true));
    }

    @Test
    @DisplayName("GET /documents/{id} returns 200 when found")
    void getDocumentByIdFound() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentResponse response = DocumentResponse.builder()
                .id(docId)
                .filename("manual.pdf")
                .status(DocumentStatus.INDEXED)
                .build();

        when(documentService.getDocument(docId)).thenReturn(response);

        mockMvc.perform(get("/documents/{id}", docId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(docId.toString()))
                .andExpect(jsonPath("$.data.filename").value("manual.pdf"));
    }

    @Test
    @DisplayName("GET /documents/{id} returns 404 when not found")
    void getDocumentByIdNotFound() throws Exception {
        UUID docId = UUID.randomUUID();
        when(documentService.getDocument(docId)).thenThrow(new ResourceNotFoundException("Document", docId));

        mockMvc.perform(get("/documents/{id}", docId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("GET /documents/{id}/chunks returns paginated chunks")
    void getDocumentChunks() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentChunkResponse chunk = DocumentChunkResponse.builder()
                .chunkId("chunk-1")
                .documentId(docId)
                .chunkIndex(0)
                .content("Sample chunk content")
                .metadata(Map.of("chunkIndex", 0))
                .build();

        PageResponse<DocumentChunkResponse> page = PageResponse.<DocumentChunkResponse>builder()
                .content(List.of(chunk))
                .page(0)
                .size(5)
                .totalElements(1)
                .totalPages(1)
                .first(true)
                .last(true)
                .build();

        when(documentService.getDocumentChunks(docId, 0, 5)).thenReturn(page);

        mockMvc.perform(get("/documents/{id}/chunks", docId)
                        .param("page", "0")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].chunkId").value("chunk-1"))
                .andExpect(jsonPath("$.data.content[0].content").value("Sample chunk content"));
    }

    @Test
    @DisplayName("POST /documents/search returns 400 when query is blank")
    void searchDocumentsValidationError() throws Exception {
        mockMvc.perform(post("/documents/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"   \",\"topK\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("query"));
    }

    @Test
    @DisplayName("POST /documents/search returns 200 with search hits")
    void searchDocumentsSuccess() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentSearchResultResponse hit = DocumentSearchResultResponse.builder()
                .chunkId("chunk-42")
                .documentId(docId)
                .filename("rag.pdf")
                .content("pgvector stores embeddings")
                .score(0.92)
                .metadata(Map.of("filename", "rag.pdf"))
                .build();

        when(documentService.searchDocuments(any(DocumentSearchRequest.class))).thenReturn(List.of(hit));

        mockMvc.perform(post("/documents/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"pgvector\",\"topK\":5,\"similarityThreshold\":0.5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].chunkId").value("chunk-42"))
                .andExpect(jsonPath("$.data[0].score").value(0.92));
    }

    @Test
    @DisplayName("PATCH /documents/{id}/metadata updates metadata and returns 200")
    void updateDocumentMetadata() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentResponse response = DocumentResponse.builder()
                .id(docId)
                .filename("policy.pdf")
                .metadata(Map.of("owner", "security"))
                .build();

        when(documentService.updateDocumentMetadata(eq(docId), any(DocumentMetadataUpdateRequest.class)))
                .thenReturn(response);

        mockMvc.perform(patch("/documents/{id}/metadata", docId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"metadata\":{\"owner\":\"security\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(docId.toString()))
                .andExpect(jsonPath("$.data.metadata.owner").value("security"));
    }

    @Test
    @DisplayName("POST /documents/{id}/reindex returns 200 with chunk counts")
    void reindexDocument() throws Exception {
        UUID docId = UUID.randomUUID();
        ReindexResponse response = ReindexResponse.builder()
                .documentId(docId)
                .previousChunkCount(3)
                .newChunkCount(5)
                .status(DocumentStatus.INDEXED)
                .message("Reindexed successfully")
                .build();

        when(documentService.reindexDocument(docId)).thenReturn(response);

        mockMvc.perform(post("/documents/{id}/reindex", docId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.documentId").value(docId.toString()))
                .andExpect(jsonPath("$.data.previousChunkCount").value(3))
                .andExpect(jsonPath("$.data.newChunkCount").value(5))
                .andExpect(jsonPath("$.data.status").value("INDEXED"));
    }

    @Test
    @DisplayName("DELETE /documents/{id}/embeddings returns 200")
    void deleteDocumentEmbeddings() throws Exception {
        UUID docId = UUID.randomUUID();
        DeleteResponse response = DeleteResponse.builder()
                .id(docId)
                .deleted(true)
                .embeddingsRemoved(7L)
                .message("Embeddings deleted")
                .build();

        when(documentService.deleteDocumentEmbeddings(docId)).thenReturn(response);

        mockMvc.perform(delete("/documents/{id}/embeddings", docId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(docId.toString()))
                .andExpect(jsonPath("$.data.deleted").value(true))
                .andExpect(jsonPath("$.data.embeddingsRemoved").value(7));
    }

    @Test
    @DisplayName("DELETE /documents/{id} returns 200")
    void deleteDocument() throws Exception {
        UUID docId = UUID.randomUUID();
        DeleteResponse response = DeleteResponse.builder()
                .id(docId)
                .deleted(true)
                .embeddingsRemoved(7L)
                .message("Document and embeddings deleted")
                .build();

        when(documentService.deleteDocument(docId)).thenReturn(response);

        mockMvc.perform(delete("/documents/{id}", docId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(docId.toString()))
                .andExpect(jsonPath("$.data.deleted").value(true));
    }
}
