package com.paperx.paper;

public record PaperParseCallbackRequest(
        String status,
        Integer pageCount,
        Integer paragraphCount,
        String errorCode,
        String errorMessage
) {
}
