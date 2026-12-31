package com.amsidh.mvc.exception;

/**
 * Thrown when attempting to upload a document whose content checksum already exists.
 */
public class DuplicateDocumentException extends DocMindException {

    public DuplicateDocumentException(String message) {
        super(ErrorCode.DUPLICATE_DOCUMENT, message);
    }

    public DuplicateDocumentException(String filename, String checksumSha256) {
        super(ErrorCode.DUPLICATE_DOCUMENT,
                "A duplicate document already exists (filename: " + filename + ", checksum: " + checksumSha256 + ").");
    }
}
