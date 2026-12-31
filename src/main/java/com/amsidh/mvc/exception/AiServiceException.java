package com.amsidh.mvc.exception;

/**
 * Thrown when an AI model call or embedding generation fails.
 */
public class AiServiceException extends DocMindException {

    public AiServiceException(String message) {
        super(ErrorCode.AI_SERVICE_ERROR, message);
    }

    public AiServiceException(String message, Throwable cause) {
        super(ErrorCode.AI_SERVICE_ERROR, message, cause);
    }
}
