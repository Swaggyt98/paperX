package com.paperx.qa;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AiAgentResponse(
        String status,
        String answer,
        List<Citation> citations,
        String evidenceLevel,
        List<RetrievedPaper> retrievedPapers,
        String uncertainty,
        String errorCode,
        List<String> missingEvidence,
        List<String> suggestedPaperDirections,
        Retrieval retrieval,
        List<ReviewBucket> reviewBuckets
) {
    public AiAgentResponse {
        if (reviewBuckets == null) {
            reviewBuckets = List.of();
        }
    }

    public AiAgentResponse(
            String status,
            String answer,
            List<Citation> citations,
            String evidenceLevel,
            List<RetrievedPaper> retrievedPapers,
            String uncertainty,
            String errorCode,
            List<String> missingEvidence,
            List<String> suggestedPaperDirections,
            Retrieval retrieval
    ) {
        this(status, answer, citations, evidenceLevel, retrievedPapers, uncertainty, errorCode, missingEvidence,
                suggestedPaperDirections, retrieval, List.of());
    }

    public boolean isRefused() {
        return "REFUSED".equals(status);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Citation(
            String label,
            String chunkId,
            Long paperId,
            Long paragraphId,
            Integer pageNo,
            String quoteText,
            String supportClaim
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RetrievedPaper(Long paperId, Double score) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Retrieval(
            List<String> chunkIds,
            List<RetrievalHit> hits,
            Integer topK,
            Boolean fallbackUsed
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RetrievalHit(String chunkId, Long paperId, List<Long> paragraphIds) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReviewBucket(
            String bucketType,
            String label,
            String summary,
            List<String> chunkIds,
            List<Long> paperIds
    ) {
    }
}
