package com.amsidh.mvc.dto.common;

import com.amsidh.mvc.config.TraceIdFilter;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;

/**
 * Unified, generic REST API response envelope shared by all JSON success and error responses.
 * <p>
 * Server-Sent Events ({@code text/event-stream}) endpoints such as {@code POST /chat/stream}
 * intentionally stream raw SSE frames instead of wrapping in this JSON envelope.
 * </p>
 *
 * @param <T> payload type returned in {@code data} on success
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Standard API response envelope shared across all JSON endpoints (success and error)")
public class ApiResponse<T> {

    public static final String DEFAULT_SUCCESS_MESSAGE = "Request processed successfully.";
    public static final String DEFAULT_CREATED_MESSAGE = "Resource created successfully.";

    @Schema(description = "Indicates whether the request succeeded", example = "true")
    private boolean success;

    @Schema(description = "HTTP status code", example = "200")
    private int status;

    @Schema(description = "Human-readable outcome or error message", example = "Request processed successfully.")
    private String message;

    @Schema(description = "Response payload on success (omitted on error)")
    private T data;

    @Schema(description = "Structured error details on failure (omitted on success)")
    private ApiError error;

    @Schema(description = "Request URI path", example = "/docmind/api/v1/documents")
    private String path;

    @Schema(description = "Correlation trace ID echoed in the X-Trace-Id response header",
            example = "623bdc8e-2855-48fc-a99b-20e98d9e16c2")
    private String traceId;

    @Schema(description = "UTC timestamp when the response was generated", example = "2027-01-02T12:00:00Z")
    private Instant timestamp;

    public static <T> ApiResponse<T> ok(T data) {
        return of(HttpStatus.OK, data, DEFAULT_SUCCESS_MESSAGE);
    }

    public static <T> ApiResponse<T> ok(T data, String message) {
        return of(HttpStatus.OK, data, message);
    }

    public static <T> ApiResponse<T> created(T data, String message) {
        return of(HttpStatus.CREATED, data, message != null ? message : DEFAULT_CREATED_MESSAGE);
    }

    public static <T> ApiResponse<T> of(HttpStatus status, T data, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .status(status.value())
                .message(message)
                .data(data)
                .path(TraceIdFilter.currentPath())
                .traceId(TraceIdFilter.currentTraceId())
                .timestamp(Instant.now())
                .build();
    }

    public static ApiResponse<Void> error(HttpStatus status,
                                          String errorCode,
                                          String message,
                                          String path,
                                          String traceId,
                                          List<FieldValidationError> fieldErrors) {
        ApiError apiError = ApiError.builder()
                .error(status.getReasonPhrase())
                .errorCode(errorCode)
                .fieldErrors(fieldErrors == null || fieldErrors.isEmpty() ? null : fieldErrors)
                .build();

        return ApiResponse.<Void>builder()
                .success(false)
                .status(status.value())
                .message(message)
                .error(apiError)
                .path(path)
                .traceId(traceId)
                .timestamp(Instant.now())
                .build();
    }
}
