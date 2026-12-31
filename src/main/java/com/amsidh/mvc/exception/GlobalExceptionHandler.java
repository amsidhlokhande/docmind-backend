package com.amsidh.mvc.exception;

import com.amsidh.mvc.dto.common.ApiErrorResponse;
import com.amsidh.mvc.dto.common.FieldValidationError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.StringUtils;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Centralized REST exception handler producing consistent {@link ApiErrorResponse} payloads
 * with trace correlation IDs and without leaking stack traces, SQL, or secrets.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    private static final Pattern SAFE_TRACE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{1,64}$");
    private static final int MAX_REJECTED_VALUE_LENGTH = 200;
    private static final Set<String> SENSITIVE_FIELD_KEYWORDS = Set.of(
            "password", "passwd", "secret", "token", "apikey", "api_key", "authorization", "credential"
    );

    @ExceptionHandler(DocMindException.class)
    public ResponseEntity<ApiErrorResponse> handleDocMindException(DocMindException ex, HttpServletRequest request) {
        ErrorCode errorCode = ex.getErrorCode() != null ? ex.getErrorCode() : ErrorCode.INTERNAL_ERROR;
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        String safeMessage = sanitizeMessage(ex.getMessage(), errorCode.getDefaultMessage());
        logByStatus(errorCode.getHttpStatus(), errorCode.getCode(), path, traceId, safeMessage, ex);
        return buildResponse(errorCode, safeMessage, path, traceId, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                         HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        List<FieldValidationError> fieldErrors = new ArrayList<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.add(FieldValidationError.builder()
                    .field(fe.getField())
                    .rejectedValue(sanitizeRejectedValue(fe.getField(), fe.getRejectedValue()))
                    .message(sanitizeMessage(fe.getDefaultMessage(), "Invalid value"))
                    .build());
        }
        ex.getBindingResult().getGlobalErrors().forEach(ge -> fieldErrors.add(FieldValidationError.builder()
                .field(ge.getObjectName())
                .message(sanitizeMessage(ge.getDefaultMessage(), "Invalid request"))
                .build()));

        log.warn("Validation failed [traceId={}, path={}, code={}, errors={}]",
                traceId, path, ErrorCode.VALIDATION_FAILED.getCode(), fieldErrors.size());
        return buildResponse(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.getDefaultMessage(),
                path, traceId, fieldErrors);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleHandlerMethodValidation(HandlerMethodValidationException ex,
                                                                          HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        List<FieldValidationError> fieldErrors = new ArrayList<>();

        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            String paramName = result.getMethodParameter().getParameterName();
            String field = paramName != null ? paramName : "parameter";
            for (MessageSourceResolvable resolvable : result.getResolvableErrors()) {
                String message = sanitizeMessage(resolvable.getDefaultMessage(), "Invalid value");
                Object rejectedValue = resolvable instanceof FieldError fe
                        ? sanitizeRejectedValue(fe.getField(), fe.getRejectedValue())
                        : sanitizeRejectedValue(field, result.getArgument());
                String resolvedField = resolvable instanceof FieldError fe ? fe.getField() : field;
                fieldErrors.add(FieldValidationError.builder()
                        .field(resolvedField)
                        .rejectedValue(rejectedValue)
                        .message(message)
                        .build());
            }
        }

        if (ex.isForReturnValue()) {
            log.error("Return value validation failed [traceId={}, path={}]", traceId, path, ex);
            return buildResponse(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.getDefaultMessage(),
                    path, traceId, null);
        }

        log.warn("Method parameter validation failed [traceId={}, path={}, code={}, errors={}]",
                traceId, path, ErrorCode.VALIDATION_FAILED.getCode(), fieldErrors.size());
        return buildResponse(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.getDefaultMessage(),
                path, traceId, fieldErrors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException ex,
                                                                      HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        List<FieldValidationError> fieldErrors = new ArrayList<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            String propertyPath = violation.getPropertyPath() != null ? violation.getPropertyPath().toString() : "parameter";
            fieldErrors.add(FieldValidationError.builder()
                    .field(propertyPath)
                    .rejectedValue(sanitizeRejectedValue(propertyPath, violation.getInvalidValue()))
                    .message(sanitizeMessage(violation.getMessage(), "Invalid value"))
                    .build());
        }

        log.warn("Constraint violation [traceId={}, path={}, code={}, errors={}]",
                traceId, path, ErrorCode.VALIDATION_FAILED.getCode(), fieldErrors.size());
        return buildResponse(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.getDefaultMessage(),
                path, traceId, fieldErrors);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex,
                                                                        HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        log.warn("Upload size exceeded [traceId={}, path={}, code={}]",
                traceId, path, ErrorCode.FILE_SIZE_EXCEEDED.getCode());
        return buildResponse(ErrorCode.FILE_SIZE_EXCEEDED,
                "Uploaded file or request exceeds the maximum allowed size.", path, traceId, null);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingRequestPart(MissingServletRequestPartException ex,
                                                                     HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        String message = "Required multipart part '" + ex.getRequestPartName() + "' is missing.";
        log.warn("Missing request part [traceId={}, path={}, part={}]", traceId, path, ex.getRequestPartName());
        return buildResponse(ErrorCode.BAD_REQUEST, message, path, traceId, null);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingRequestParameter(MissingServletRequestParameterException ex,
                                                                          HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        String message = "Required request parameter '" + ex.getParameterName() + "' is missing.";
        log.warn("Missing request parameter [traceId={}, path={}, param={}]", traceId, path, ex.getParameterName());
        return buildResponse(ErrorCode.BAD_REQUEST, message, path, traceId, null);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                               HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        String requiredType = ex.getRequiredType() != null ? ex.getRequiredType().getSimpleName() : "expected type";
        String message = "Invalid value for parameter '" + ex.getName() + "'; expected " + requiredType + ".";
        log.warn("Argument type mismatch [traceId={}, path={}, param={}, expectedType={}]",
                traceId, path, ex.getName(), requiredType);
        return buildResponse(ErrorCode.BAD_REQUEST, message, path, traceId, null);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMessageNotReadable(HttpMessageNotReadableException ex,
                                                                     HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        log.warn("Malformed request body [traceId={}, path={}]", traceId, path);
        return buildResponse(ErrorCode.BAD_REQUEST,
                "Request body is missing or malformed JSON.", path, traceId, null);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex,
                                                                        HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        log.warn("Unsupported media type [traceId={}, path={}, contentType={}]",
                traceId, path, ex.getContentType());
        return buildResponse(ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                ErrorCode.UNSUPPORTED_MEDIA_TYPE.getDefaultMessage(), path, traceId, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex,
                                                                     HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        String message = "HTTP method '" + ex.getMethod() + "' is not supported for this endpoint.";
        log.warn("Method not allowed [traceId={}, path={}, method={}]", traceId, path, ex.getMethod());
        return buildResponse(ErrorCode.METHOD_NOT_ALLOWED, message, path, traceId, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoResourceFound(NoResourceFoundException ex,
                                                                  HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        log.warn("Resource not found [traceId={}, path={}]", traceId, path);
        return buildResponse(ErrorCode.RESOURCE_NOT_FOUND,
                "The requested endpoint or resource was not found.", path, traceId, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex,
                                                                         HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        log.warn("Data integrity violation [traceId={}, path={}, code={}]",
                traceId, path, ErrorCode.DATA_INTEGRITY_VIOLATION.getCode());
        return buildResponse(ErrorCode.DATA_INTEGRITY_VIOLATION,
                ErrorCode.DATA_INTEGRITY_VIOLATION.getDefaultMessage(), path, traceId, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpectedException(Exception ex, HttpServletRequest request) {
        String traceId = resolveTraceId(request);
        String path = safePath(request);
        log.error("Unhandled exception [traceId={}, path={}]", traceId, path, ex);
        return buildResponse(ErrorCode.INTERNAL_ERROR,
                ErrorCode.INTERNAL_ERROR.getDefaultMessage(), path, traceId, null);
    }

    private ResponseEntity<ApiErrorResponse> buildResponse(ErrorCode errorCode,
                                                           String message,
                                                           String path,
                                                           String traceId,
                                                           List<FieldValidationError> fieldErrors) {
        HttpStatus status = errorCode.getHttpStatus();
        ApiErrorResponse body = ApiErrorResponse.builder()
                .timestamp(Instant.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .errorCode(errorCode.getCode())
                .message(message)
                .path(path)
                .traceId(traceId)
                .fieldErrors(fieldErrors == null || fieldErrors.isEmpty() ? null : fieldErrors)
                .build();
        return ResponseEntity.status(status)
                .header(TRACE_ID_HEADER, traceId)
                .body(body);
    }

    private void logByStatus(HttpStatus status,
                             String errorCode,
                             String path,
                             String traceId,
                             String message,
                             Exception ex) {
        if (status.is5xxServerError()) {
            log.error("Server error [traceId={}, path={}, status={}, code={}, message={}]",
                    traceId, path, status.value(), errorCode, message, ex);
        } else {
            log.warn("Client error [traceId={}, path={}, status={}, code={}, message={}]",
                    traceId, path, status.value(), errorCode, message);
        }
    }

    private String resolveTraceId(HttpServletRequest request) {
        if (request != null) {
            String headerValue = request.getHeader(TRACE_ID_HEADER);
            if (StringUtils.hasText(headerValue)) {
                String trimmed = headerValue.trim();
                if (SAFE_TRACE_ID_PATTERN.matcher(trimmed).matches()) {
                    return trimmed;
                }
            }
        }
        return UUID.randomUUID().toString();
    }

    private String safePath(HttpServletRequest request) {
        return request != null && request.getRequestURI() != null ? request.getRequestURI() : "";
    }

    private String sanitizeMessage(String candidate, String fallback) {
        if (!StringUtils.hasText(candidate)) {
            return fallback;
        }
        return candidate.replaceAll("[\\r\\n\\t]+", " ").trim();
    }

    private Object sanitizeRejectedValue(String field, Object value) {
        if (value == null) {
            return null;
        }
        if (field != null) {
            String lower = field.toLowerCase(Locale.ROOT);
            for (String keyword : SENSITIVE_FIELD_KEYWORDS) {
                if (lower.contains(keyword)) {
                    return "***";
                }
            }
        }
        if (value instanceof String str && str.length() > MAX_REJECTED_VALUE_LENGTH) {
            return str.substring(0, MAX_REJECTED_VALUE_LENGTH) + "...(truncated)";
        }
        return value;
    }
}
