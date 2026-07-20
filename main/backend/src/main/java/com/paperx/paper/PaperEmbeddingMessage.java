package com.paperx.paper;

import java.io.Serializable;

public record PaperEmbeddingMessage(
        Long paperId,
        Long knowledgeBaseId,
        String embeddingVersion
) implements Serializable {
}
