package com.paperx.paper;

public record PaperUploadResponse(
        Long paperId,
        Long parseTaskId,
        String status
) {
}
