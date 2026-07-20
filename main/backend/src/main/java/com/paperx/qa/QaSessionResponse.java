package com.paperx.qa;

import java.time.Instant;

public record QaSessionResponse(
        Long sessionId,
        Long knowledgeBaseId,
        String title,
        Instant createdAt,
        Instant updatedAt
) {
}
