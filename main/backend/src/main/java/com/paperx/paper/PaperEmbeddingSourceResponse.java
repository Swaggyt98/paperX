package com.paperx.paper;

import java.util.List;

public record PaperEmbeddingSourceResponse(
        Long paperId,
        Long knowledgeBaseId,
        String embeddingStatus,
        String embeddingVersion,
        List<PaperParagraphResponse> paragraphs
) {
}
