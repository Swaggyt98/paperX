package com.paperx.paper;

import java.time.Instant;

/**
 * Persistent row for {@code paper_structured_cards}.
 *
 * <p>One row per paper. The nine content fields mirror the columns defined in
 * TDD §6.2 and are nullable because the generator may legitimately leave a
 * section blank when the paper does not provide it. {@code status} follows
 * the state machine {@code PENDING -> SUCCEEDED | FAILED} and the error
 * fields are only populated when status is FAILED.
 */
public record PaperStructuredCard(
        Long id,
        Long paperId,
        String researchProblem,
        String method,
        String experimentSetup,
        String datasets,
        String baselines,
        String results,
        String conclusions,
        String limitations,
        String recommendedQuestions,
        String status,
        String errorCode,
        String errorMessage,
        Instant generatedAt,
        Instant updatedAt
) {
}