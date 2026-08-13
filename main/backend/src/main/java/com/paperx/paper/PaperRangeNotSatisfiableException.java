package com.paperx.paper;

public class PaperRangeNotSatisfiableException extends RuntimeException {
    private final long fileSize;

    public PaperRangeNotSatisfiableException(long fileSize) {
        this.fileSize = fileSize;
    }

    public long fileSize() {
        return fileSize;
    }
}
