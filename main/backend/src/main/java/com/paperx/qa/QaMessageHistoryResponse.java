package com.paperx.qa;

import java.time.Instant;
import java.util.List;

public record QaMessageHistoryResponse(
        Long messageId,
        String role,
        String content,
        String answerMode,
        String evidenceLevel,
        String status,
        String errorCode,
        String uncertainty,
        Instant createdAt,
        List<?> citations
) {
}
