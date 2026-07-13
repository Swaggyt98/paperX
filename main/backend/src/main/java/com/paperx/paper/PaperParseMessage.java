package com.paperx.paper;

import java.io.Serializable;

public record PaperParseMessage(
        Long paperId,
        Long parseTaskId,
        Long knowledgeBaseId,
        String objectKey
) implements Serializable {
}
