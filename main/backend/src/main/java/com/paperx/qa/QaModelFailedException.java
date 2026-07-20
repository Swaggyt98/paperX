package com.paperx.qa;

public class QaModelFailedException extends RuntimeException {
    public QaModelFailedException() {
        super("The AI model could not complete the answer.");
    }
}
