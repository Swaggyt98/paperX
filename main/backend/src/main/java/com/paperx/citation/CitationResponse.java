package com.paperx.citation;

import com.paperx.paper.PdfLocation;

public record CitationResponse(
        Long citationId,
        String quoteText,
        Long paperId,
        String paperTitle,
        Long paragraphId,
        Integer pageNo,
        PdfLocation location,
        CitationKind kind,
        Integer targetNo,
        String caption
) {
}
