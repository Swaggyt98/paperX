package com.paperx.graph;

import java.util.List;

public record GraphNodeDetail(
        Long id,
        Long kbId,
        String nodeType,
        String label,
        Long paperId,
        String propertiesJson,
        List<RelatedPaper> relatedPapers,
        List<RelatedParagraph> relatedParagraphs
) {}