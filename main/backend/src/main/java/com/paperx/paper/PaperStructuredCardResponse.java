package com.paperx.paper;

import java.time.Instant;

/**
 * External response shape for {@link PaperStructuredCard}. Mirrors the
 * persistent record but omits the internal {@code id} (which is not
 * meaningful for the front-end) and the bookkeeping {@code updatedAt}.
 */
public record PaperStructuredCardResponse(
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
        Instant generatedAt
) {
    public static PaperStructuredCardResponse from(PaperStructuredCard card) {
        return new PaperStructuredCardResponse(
                card.paperId(),
                card.researchProblem(),
                card.method(),
                card.experimentSetup(),
                card.datasets(),
                card.baselines(),
                card.results(),
                card.conclusions(),
                card.limitations(),
                card.recommendedQuestions(),
                card.status(),
                card.errorCode(),
                card.errorMessage(),
                card.generatedAt()
        );
    }
}