package com.amsidh.mvc.dto.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * Standardized API error response returned by {@code GlobalExceptionHandler}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Standardized error response payload")
public class ApiErrorResponse {

    @Schema(description = "UTC timestamp when the error occurred", example = "2026-12-31T22:00:00Z")
    private Instant timestamp;

    @Schema(description = "HTTP status code", example = "400")
    private int status;

    @Schema(description = "HTTP status reason phrase", example = "Bad Request")
    private String error;

    @Schema(description = "Application-specific machine-readable error code", example = "VALIDATION_FAILED")
    private String errorCode;

    @Schema(description = "Safe, human-readable error message", example = "Request validation failed.")
    private String message;

    @Schema(description = "Request path where the error occurred", example = "/docmind/api/v1/chat/ask")
    private String path;

    @Schema(description = "Correlation trace identifier for log lookup", example = "550e8400-e29b-41d4-a716-446655440000")
    private String traceId;

    @Schema(description = "Field-level validation errors, present only for validation failures")
    private List<FieldValidationError> fieldErrors;
}
