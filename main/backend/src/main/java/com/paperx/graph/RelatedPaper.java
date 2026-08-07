package com.paperx.graph;

public record RelatedPaper(
        Long paperId,
        String label,
        String edgeType,
        Double weight
) {}