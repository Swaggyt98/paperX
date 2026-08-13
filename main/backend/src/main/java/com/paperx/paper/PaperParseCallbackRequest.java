package com.paperx.paper;

import java.util.List;

public record PaperParseCallbackRequest(
        String status,
        Integer pageCount,
        Integer paragraphCount,
        List<PaperParseParagraphRequest> paragraphs,
        String errorCode,
        String errorMessage
) {
}

record PaperParseParagraphRequest(
        Integer pageNo,
        Integer paragraphIndex,
        String text,
        PdfLocation location
) {
}
