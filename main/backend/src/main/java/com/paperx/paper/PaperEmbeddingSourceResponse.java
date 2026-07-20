package com.paperx.paper;

import java.util.List;

public record PaperEmbeddingSourceResponse(
        Long paperId,
        Long knowledgeBaseId,
        List<PaperParagraphResponse> paragraphs
) {
}
