package com.amsidh.mvc.exception;

/**
 * Thrown when a requested document, conversation, or other resource does not exist.
 */
public class ResourceNotFoundException extends DocMindException {

    public ResourceNotFoundException(String message) {
        super(ErrorCode.RESOURCE_NOT_FOUND, message);
    }

    public ResourceNotFoundException(String resourceName, Object identifier) {
        super(ErrorCode.RESOURCE_NOT_FOUND, resourceName + " not found with id: " + identifier);
    }
}
