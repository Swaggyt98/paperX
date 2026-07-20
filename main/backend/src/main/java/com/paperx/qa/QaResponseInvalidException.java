package com.paperx.qa;

public class QaResponseInvalidException extends RuntimeException {
    public QaResponseInvalidException() {
        super("The AI response did not satisfy the citation contract.");
    }
}
