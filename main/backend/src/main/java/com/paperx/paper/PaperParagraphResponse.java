package com.paperx.paper;

public record PaperParagraphResponse(
        Long id,
        Integer pageNo,
        Integer paragraphIndex,
        String text
) {
}
