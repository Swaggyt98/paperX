package com.paperx.paper;

import java.util.List;

public record PaperDetailResponse(
        PaperResponse paper,
        List<PaperParagraphResponse> paragraphs,
        PaperStructuredCardResponse card
) {
}
