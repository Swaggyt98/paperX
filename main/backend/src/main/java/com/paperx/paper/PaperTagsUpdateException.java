package com.paperx.paper;

/**
 * Thrown when a paper tag update payload is invalid. Surfaces as
 * {@code PAPER_TAGS_INVALID} via {@link com.paperx.common.GlobalExceptionHandler}.
 */
public class PaperTagsUpdateException extends RuntimeException {
    public PaperTagsUpdateException(String message) {
        super(message);
    }
}