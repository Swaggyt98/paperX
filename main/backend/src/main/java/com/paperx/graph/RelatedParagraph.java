package com.paperx.graph;

public record RelatedParagraph(
        Long paragraphId,
        Long paperId,
        Integer pageNo,
        String quote,
        String edgeType
) {}