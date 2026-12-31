package com.amsidh.mvc.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * Canonical error codes mapped to HTTP statuses and safe default messages.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    BAD_REQUEST(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "The request is invalid."),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request validation failed."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested resource was not found."),
    DUPLICATE_DOCUMENT(HttpStatus.CONFLICT, "DUPLICATE_DOCUMENT", "A document with identical content already exists."),
    UNSUPPORTED_FILE_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_FILE_TYPE", "The uploaded file type is not supported."),
    INVALID_FILE(HttpStatus.BAD_REQUEST, "INVALID_FILE", "The uploaded file is invalid or empty."),
    FILE_SIZE_EXCEEDED(HttpStatus.CONTENT_TOO_LARGE, "FILE_SIZE_EXCEEDED", "The uploaded file exceeds the maximum allowed size."),
    DOCUMENT_PROCESSING_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "DOCUMENT_PROCESSING_FAILED", "Failed to process the document."),
    VECTOR_STORE_ERROR(HttpStatus.BAD_GATEWAY, "VECTOR_STORE_ERROR", "A vector store operation failed."),
    AI_SERVICE_ERROR(HttpStatus.BAD_GATEWAY, "AI_SERVICE_ERROR", "The AI service failed to process the request."),
    DATA_INTEGRITY_VIOLATION(HttpStatus.CONFLICT, "DATA_INTEGRITY_VIOLATION", "The operation violated a data integrity constraint."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "HTTP method is not supported for this endpoint."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "The request media type is not supported."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected internal error occurred.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String defaultMessage;
}
