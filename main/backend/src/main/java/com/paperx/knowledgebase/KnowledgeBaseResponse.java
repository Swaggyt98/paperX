package com.paperx.knowledgebase;

import java.util.List;

public record KnowledgeBaseResponse(
        Long id,
        Long ownerId,
        String name,
        String researchArea,
        String description,
        List<String> tags,
        String visibility,
        String domain
) {
}
