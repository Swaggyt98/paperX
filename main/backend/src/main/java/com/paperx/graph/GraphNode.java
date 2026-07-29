package com.paperx.graph;

public record GraphNode(
        Long id,
        Long kbId,
        String nodeType,
        String label,
        Long paperId,
        String propertiesJson
) {}
