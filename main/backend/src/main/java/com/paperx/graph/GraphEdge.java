package com.paperx.graph;

public record GraphEdge(
        Long id,
        Long kbId,
        Long sourceId,
        Long targetId,
        String edgeType,
        Long evidenceParagraphId,
        Double weight
) {}
