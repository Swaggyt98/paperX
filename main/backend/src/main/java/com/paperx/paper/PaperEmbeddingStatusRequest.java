package com.paperx.paper;

public record PaperEmbeddingStatusRequest(
        PaperEmbeddingStatus status,
        String errorCode,
        String errorMessage
) {
}
