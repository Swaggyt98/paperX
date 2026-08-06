package com.paperx.paper;

public class PaperPermissionDeniedException extends RuntimeException {
    public PaperPermissionDeniedException() {
        super("User is not allowed to upload papers.");
    }
}
