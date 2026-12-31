package com.amsidh.mvc.exception;

import lombok.Getter;

/**
 * Base runtime exception for all domain and integration errors in DocMind.
 */
@Getter
public class DocMindException extends RuntimeException {

    private final ErrorCode errorCode;

    public DocMindException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
    }

    public DocMindException(ErrorCode errorCode, String message) {
        super(message != null && !message.isBlank() ? message : errorCode.getDefaultMessage());
        this.errorCode = errorCode;
    }

    public DocMindException(ErrorCode errorCode, String message, Throwable cause) {
        super(message != null && !message.isBlank() ? message : errorCode.getDefaultMessage(), cause);
        this.errorCode = errorCode;
    }
}
