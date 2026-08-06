package com.paperx.admin;

import java.util.List;

public record AdminBuiltinKnowledgeBaseRequest(
        String name,
        String researchArea,
        String description,
        List<String> tags,
        String domain
) {
}
