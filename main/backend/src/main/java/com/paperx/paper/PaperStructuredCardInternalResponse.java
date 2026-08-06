package com.paperx.paper;

/**
 * Acknowledgement returned by the internal card callback. Mirrors the
 * shape used by {@link PaperParseCallbackResponse} so AI callers can reuse
 * their existing response handling.
 */
public record PaperStructuredCardInternalResponse(boolean saved) {
}