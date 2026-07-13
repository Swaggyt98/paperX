package com.paperx.knowledgebase;

import java.util.List;

public record KnowledgeBaseListResponse(List<KnowledgeBaseResponse> list, long total) {
}
