package com.paperx.paper;

import java.time.Instant;
import java.util.List;

public record PaperResponse(
        Long id,
        Long knowledgeBaseId,
        Long ownerId,
        String originalFilename,
        String contentType,
        Long fileSize,
        String status,
        Integer pageCount,
        Instant createdAt,
        List<String> tags
) {
}