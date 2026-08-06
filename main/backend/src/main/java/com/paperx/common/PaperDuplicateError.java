package com.paperx.common;

import java.util.Map;

/**
 * Body returned for PAPER_DUPLICATE so callers can resume against the
 * existing paper without polling. Combines the original {@link ApiError}
 * shape with the existing paper/parse-task identifiers.
 */
public record PaperDuplicateError(
        String code,
        String message,
        Long paperId,
        Long parseTaskId,
        String paperStatus
) {
    public Map<String, Object> toBody() {
        return Map.of(
                "code", code,
                "message", message,
                "paperId", paperId,
                "parseTaskId", parseTaskId,
                "paperStatus", paperStatus
        );
    }
}