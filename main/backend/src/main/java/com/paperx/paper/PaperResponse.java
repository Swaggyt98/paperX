package com.paperx.paper;

import java.time.Instant;

public record PaperResponse(
        Long id,
        Long knowledgeBaseId,
        Long ownerId,
        String originalFilename,
        String contentType,
        Long fileSize,
        String status,
        Integer pageCount,
        Instant createdAt
) {
}
