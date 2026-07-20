package com.paperx.paper;

public record PaperEmbeddingStatusRequest(
        PaperEmbeddingStatus status,
        String embeddingVersion,
        String errorCode,
        String errorMessage
) {
}
