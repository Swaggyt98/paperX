package com.paperx.qa;

import java.util.List;

public record QaAnswerResponse(
        Long messageId,
        String status,
        String answer,
        List<Citation> citations,
        String evidenceLevel,
        List<RetrievedPaper> retrievedPapers,
        String uncertainty,
        String errorCode,
        List<String> missingEvidence,
        List<String> suggestedPaperDirections
) {
    public record Citation(
            Long citationId,
            String label,
            Long paperId,
            String paperTitle,
            Long paragraphId,
            Integer pageNo,
            String quoteText,
            String supportClaim
    ) {
    }

    public record RetrievedPaper(Long paperId, String paperTitle, Double score) {
    }
}
