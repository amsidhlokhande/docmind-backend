package com.amsidh.mvc.exception;

/**
 * Thrown when reading from, writing to, or deleting from the vector store fails.
 */
public class VectorStoreOperationException extends DocMindException {

    public VectorStoreOperationException(String message) {
        super(ErrorCode.VECTOR_STORE_ERROR, message);
    }

    public VectorStoreOperationException(String message, Throwable cause) {
        super(ErrorCode.VECTOR_STORE_ERROR, message, cause);
    }
}
