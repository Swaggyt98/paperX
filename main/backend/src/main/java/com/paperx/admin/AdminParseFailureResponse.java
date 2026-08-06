package com.paperx.admin;

import java.time.Instant;

public record AdminParseFailureResponse(
        Long paperId,
        String originalFilename,
        Long knowledgeBaseId,
        String ownerUsername,
        String errorCode,
        String errorMessage,
        Instant startedAt,
        Instant finishedAt
) {
}
