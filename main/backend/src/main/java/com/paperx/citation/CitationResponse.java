package com.paperx.citation;

import java.util.List;

public record CitationResponse(
        Long citationId,
        String quoteText,
        Long paperId,
        String paperTitle,
        Long paragraphId,
        Integer pageNo,
        List<Double> bbox
) {
}
