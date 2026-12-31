package com.amsidh.mvc.exception;

/**
 * Thrown when an uploaded file's extension or detected MIME type is not on the allowlist.
 */
public class UnsupportedFileTypeException extends DocMindException {

    public UnsupportedFileTypeException(String message) {
        super(ErrorCode.UNSUPPORTED_FILE_TYPE, message);
    }

    public UnsupportedFileTypeException(String message, Throwable cause) {
        super(ErrorCode.UNSUPPORTED_FILE_TYPE, message, cause);
    }
}
