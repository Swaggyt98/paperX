package com.paperx.graph;

import java.util.List;

public record GraphResponse(
        List<GraphNode> nodes,
        List<GraphEdge> edges,
        boolean generated
) {}
