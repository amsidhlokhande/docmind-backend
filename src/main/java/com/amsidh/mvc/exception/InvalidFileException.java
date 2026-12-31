package com.amsidh.mvc.exception;

/**
 * Thrown when an uploaded file is missing, empty, oversized, or fails safety validation.
 */
public class InvalidFileException extends DocMindException {

    public InvalidFileException(String message) {
        super(ErrorCode.INVALID_FILE, message);
    }

    public InvalidFileException(String message, Throwable cause) {
        super(ErrorCode.INVALID_FILE, message, cause);
    }
}
