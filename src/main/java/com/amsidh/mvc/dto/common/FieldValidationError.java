package com.amsidh.mvc.dto.common;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Field-level validation error detail included in {@link ApiError} inside {@link ApiResponse}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Details for a single invalid request field or parameter")
public class FieldValidationError {

    @Schema(description = "Name of the invalid field or parameter", example = "message")
    private String field;

    @Schema(description = "Rejected value (masked for sensitive fields)", example = "")
    private Object rejectedValue;

    @Schema(description = "Human-readable validation failure reason", example = "Message must not be blank")
    private String message;
}
