package com.paperx.admin;

import java.util.List;

public record AdminBuiltinKnowledgeBaseResponse(
        Long id,
        String name,
        String researchArea,
        String description,
        List<String> tags,
        String domain,
        boolean isBuiltin
) {
}
