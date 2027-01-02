package com.amsidh.mvc.exception;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private static final String UUID_REGEX =
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("ResourceNotFoundException returns 404 with traceId and path")
    void handleResourceNotFound() throws Exception {
        mockMvc.perform(get("/test/not-found")
                        .header(GlobalExceptionHandler.TRACE_ID_HEADER, "trace-abc-123"))
                .andExpect(status().isNotFound())
                .andExpect(header().string(GlobalExceptionHandler.TRACE_ID_HEADER, "trace-abc-123"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.error").value("Not Found"))
                .andExpect(jsonPath("$.error.errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value(containsString("Document not found")))
                .andExpect(jsonPath("$.path").value("/test/not-found"))
                .andExpect(jsonPath("$.traceId").value("trace-abc-123"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("DuplicateDocumentException returns 409 CONFLICT")
    void handleDuplicateDocument() throws Exception {
        mockMvc.perform(get("/test/duplicate"))
                .andExpect(status().isConflict())
                .andExpect(header().string(GlobalExceptionHandler.TRACE_ID_HEADER, matchesPattern(UUID_REGEX)))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.message").value(containsString("guide.pdf")))
                .andExpect(jsonPath("$.path").value("/test/duplicate"))
                .andExpect(jsonPath("$.traceId").value(matchesPattern(UUID_REGEX)));
    }

    @Test
    @DisplayName("UnsupportedFileTypeException returns 415 UNSUPPORTED_MEDIA_TYPE")
    void handleUnsupportedFileType() throws Exception {
        mockMvc.perform(get("/test/unsupported-type"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("UNSUPPORTED_FILE_TYPE"))
                .andExpect(jsonPath("$.message").value("Extension .exe is not allowed"))
                .andExpect(jsonPath("$.path").value("/test/unsupported-type"))
                .andExpect(jsonPath("$.traceId").exists());
    }

    @Test
    @DisplayName("InvalidFileException returns 400 BAD_REQUEST")
    void handleInvalidFile() throws Exception {
        mockMvc.perform(get("/test/invalid-file"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("INVALID_FILE"))
                .andExpect(jsonPath("$.message").value("Uploaded file is empty"))
                .andExpect(jsonPath("$.path").value("/test/invalid-file"));
    }

    @Test
    @DisplayName("AiServiceException returns 502 BAD_GATEWAY")
    void handleAiServiceException() throws Exception {
        mockMvc.perform(get("/test/ai-error"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("AI_SERVICE_ERROR"))
                .andExpect(jsonPath("$.message").value("Upstream AI model unavailable"))
                .andExpect(jsonPath("$.path").value("/test/ai-error"));
    }

    @Test
    @DisplayName("VectorStoreOperationException returns 502 BAD_GATEWAY")
    void handleVectorStoreException() throws Exception {
        mockMvc.perform(get("/test/vector-error"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("VECTOR_STORE_ERROR"))
                .andExpect(jsonPath("$.message").value("Vector store write failed"))
                .andExpect(jsonPath("$.path").value("/test/vector-error"));
    }

    @Test
    @DisplayName("Unsafe X-Trace-Id header is replaced with a generated UUID")
    void unsafeTraceIdIsReplaced() throws Exception {
        mockMvc.perform(get("/test/invalid-file")
                        .header(GlobalExceptionHandler.TRACE_ID_HEADER, "bad trace; DROP TABLE users"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(GlobalExceptionHandler.TRACE_ID_HEADER, matchesPattern(UUID_REGEX)))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.traceId").value(matchesPattern(UUID_REGEX)));
    }

    @Test
    @DisplayName("MethodArgumentNotValidException returns 400 with fieldErrors and masks sensitive fields")
    void handleValidationErrors() throws Exception {
        String longValue = "x".repeat(250);
        String payload = """
                {
                  "query": "   ",
                  "apiKey": "sk-super-secret",
                  "note": "%s"
                }
                """.formatted(longValue);

        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value(ErrorCode.VALIDATION_FAILED.getDefaultMessage()))
                .andExpect(jsonPath("$.error.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.error.fieldErrors[?(@.field=='query')].message", hasItem("Query must not be blank")))
                .andExpect(jsonPath("$.error.fieldErrors[?(@.field=='apiKey')].rejectedValue", hasItem("***")))
                .andExpect(jsonPath("$.error.fieldErrors[?(@.field=='note')].rejectedValue",
                        hasItem(containsString("...(truncated)"))))
                .andExpect(jsonPath("$", not(containsString("sk-super-secret"))));
    }

    @Test
    @DisplayName("ConstraintViolationException returns 400 with fieldErrors populated")
    void handleConstraintViolation() throws Exception {
        mockMvc.perform(get("/test/constraint-violation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("topK"))
                .andExpect(jsonPath("$.error.fieldErrors[0].rejectedValue").value(999))
                .andExpect(jsonPath("$.error.fieldErrors[0].message").value("must be less than or equal to 50"));
    }

    @Test
    @DisplayName("MaxUploadSizeExceededException returns 413 CONTENT_TOO_LARGE")
    void handleMaxUploadSize() throws Exception {
        mockMvc.perform(get("/test/max-size"))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("FILE_SIZE_EXCEEDED"));
    }

    @Test
    @DisplayName("DataIntegrityViolationException returns 409 without leaking SQL details")
    void handleDataIntegrityViolation() throws Exception {
        mockMvc.perform(get("/test/data-integrity"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.errorCode").value("DATA_INTEGRITY_VIOLATION"))
                .andExpect(jsonPath("$.message").value(ErrorCode.DATA_INTEGRITY_VIOLATION.getDefaultMessage()))
                .andExpect(jsonPath("$.message").value(not(containsString("SELECT"))))
                .andExpect(jsonPath("$.message").value(not(containsString("documents_pkey"))));
    }

    @Test
    @DisplayName("Generic RuntimeException returns 500 without leaking internal message or stack trace")
    void handleUnexpectedRuntimeException() throws Exception {
        mockMvc.perform(get("/test/runtime-error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.error.errorCode").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value(ErrorCode.INTERNAL_ERROR.getDefaultMessage()))
                .andExpect(jsonPath("$.message").value(not(containsString("sk-secret"))))
                .andExpect(jsonPath("$.message").value(not(containsString("secret_table"))))
                .andExpect(jsonPath("$.message").value(not(containsString("RuntimeException"))))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @RestController
    @RequestMapping("/test")
    static class TestController {

        @GetMapping("/not-found")
        void notFound() {
            throw new ResourceNotFoundException("Document", UUID.fromString("11111111-1111-1111-1111-111111111111"));
        }

        @GetMapping("/duplicate")
        void duplicate() {
            throw new DuplicateDocumentException("guide.pdf", "abc123");
        }

        @GetMapping("/unsupported-type")
        void unsupportedType() {
            throw new UnsupportedFileTypeException("Extension .exe is not allowed");
        }

        @GetMapping("/invalid-file")
        void invalidFile() {
            throw new InvalidFileException("Uploaded file is empty");
        }

        @GetMapping("/ai-error")
        void aiError() {
            throw new AiServiceException("Upstream AI model unavailable");
        }

        @GetMapping("/vector-error")
        void vectorError() {
            throw new VectorStoreOperationException("Vector store write failed");
        }

        @PostMapping("/validate")
        void validate(@Valid @RequestBody ValidationPayload payload) {
            // no-op
        }

        @GetMapping("/constraint-violation")
        void constraintViolation() {
            @SuppressWarnings("unchecked")
            ConstraintViolation<Object> violation = mock(ConstraintViolation.class);
            Path path = mock(Path.class);
            when(path.toString()).thenReturn("topK");
            when(violation.getPropertyPath()).thenReturn(path);
            when(violation.getInvalidValue()).thenReturn(999);
            when(violation.getMessage()).thenReturn("must be less than or equal to 50");
            throw new ConstraintViolationException(Set.of(violation));
        }

        @GetMapping("/max-size")
        void maxSize() {
            throw new MaxUploadSizeExceededException(10_000_000L);
        }

        @GetMapping("/data-integrity")
        void dataIntegrity() {
            throw new DataIntegrityViolationException("ERROR: duplicate key value violates unique constraint \"documents_pkey\" SELECT * FROM documents");
        }

        @GetMapping("/runtime-error")
        void runtimeError() {
            throw new RuntimeException("SQL failed on secret_table with key sk-secret-999");
        }
    }

    record ValidationPayload(
            @NotBlank(message = "Query must not be blank")
            String query,
            @Size(max = 5, message = "API key too long")
            String apiKey,
            @Size(max = 10, message = "Note too long")
            String note
    ) {
    }
}
