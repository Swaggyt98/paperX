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
        List<String> missingEvidence,
        List<String> suggestedPaperDirections,
        Instant createdAt,
        List<?> citations
) {
}
