package com.paperx.paper;

/**
 * Raised when a paper upload request is rejected because the same SHA-256 file
 * hash already exists inside the target knowledge base. Carries enough state
 * for the API layer to return the existing paper id and its most recent parse
 * task so callers can resume against the canonical copy.
 */
public class PaperDuplicateException extends RuntimeException {
    private final Long paperId;
    private final Long parseTaskId;
    private final String paperStatus;

    public PaperDuplicateException(Long paperId, Long parseTaskId, String paperStatus) {
        super("Paper already exists with the same file hash.");
        this.paperId = paperId;
        this.parseTaskId = parseTaskId;
        this.paperStatus = paperStatus;
    }

    public Long paperId() {
        return paperId;
    }

    public Long parseTaskId() {
        return parseTaskId;
    }

    public String paperStatus() {
        return paperStatus;
    }
}