package com.paperx.paper;

/**
 * Raised when an AI callback supplies a status outside the allowed set,
 * an unknown error code, or a missing/invalid fields payload for a
 * SUCCEEDED transition. Mapped to {@code 400 CARD_INVALID_REQUEST} by
 * {@link com.paperx.common.GlobalExceptionHandler}.
 */
public class PaperStructuredCardInvalidStatusException extends RuntimeException {
    public PaperStructuredCardInvalidStatusException(String message) {
        super(message);
    }
}