package com.amsidh.mvc.dto.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Structured error details nested inside {@link ApiResponse} when {@code success} is {@code false}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Structured error details returned inside ApiResponse when a request fails")
public class ApiError {

    @Schema(description = "HTTP status reason phrase", example = "Bad Request")
    private String error;

    @Schema(description = "Machine-readable application error code", example = "VALIDATION_FAILED")
    private String errorCode;

    @Schema(description = "Optional list of field-level validation failures")
    private List<FieldValidationError> fieldErrors;
}
