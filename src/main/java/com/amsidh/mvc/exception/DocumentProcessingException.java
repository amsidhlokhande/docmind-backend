package com.amsidh.mvc.exception;

/**
 * Thrown when document parsing, text extraction, or chunking fails.
 */
public class DocumentProcessingException extends DocMindException {

    public DocumentProcessingException(String message) {
        super(ErrorCode.DOCUMENT_PROCESSING_FAILED, message);
    }

    public DocumentProcessingException(String message, Throwable cause) {
        super(ErrorCode.DOCUMENT_PROCESSING_FAILED, message, cause);
    }
}
