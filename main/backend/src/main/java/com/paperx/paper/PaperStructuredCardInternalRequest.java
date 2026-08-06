package com.paperx.paper;

import java.util.List;

/**
 * Body of {@code POST /api/v1/internal/papers/{paperId}/structured-card}.
 *
 * <p>Sent by the AI service after it finishes a card generation pass. The
 * status field selects which terminal transition is being recorded;
 * {@code fields} is required for SUCCEEDED and ignored otherwise; the error
 * fields are required for FAILED.
 */
public record PaperStructuredCardInternalRequest(
        String status,
        PaperStructuredCardFields fields,
        String errorCode,
        String errorMessage
) {
    public record PaperStructuredCardFields(
            String researchProblem,
            String method,
            String experimentSetup,
            String datasets,
            String baselines,
            String results,
            String conclusions,
            String limitations,
            List<String> recommendedQuestions
    ) {
    }
}