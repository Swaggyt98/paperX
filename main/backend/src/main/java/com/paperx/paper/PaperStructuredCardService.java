package com.paperx.paper;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Set;

/**
 * Coordinates reads and writes for {@code paper_structured_cards}.
 *
 * <p>The service owns the validation that protects the {@code status} state
 * machine and the supported error code allow-list. Direct repository
 * callers should not be introduced; if a future caller needs to bypass this
 * service they must replicate the same validations.
 */
@Service
public class PaperStructuredCardService {

    public static final Set<String> SUPPORTED_ERROR_CODES = Set.of(
            "CARD_MODEL_FAILED",
            "CARD_SOURCE_NOT_FOUND",
            "CARD_INVALID_OUTPUT"
    );

    private final PaperStructuredCardRepository repository;

    public PaperStructuredCardService(PaperStructuredCardRepository repository) {
        this.repository = repository;
    }

    public java.util.Optional<PaperStructuredCard> getByPaperId(Long paperId) {
        return repository.findByPaperId(paperId);
    }

    /**
     * Mark a paper as queued for card generation. Idempotent: the unique
     * index guarantees one row per paper regardless of how many times this
     * is called for the same paper id.
     */
    public void initPending(Long paperId) {
        repository.upsertPending(paperId);
    }

    /**
     * Apply an AI-side callback. Status and error codes are validated
     * here so the controller stays a thin HTTP adapter.
     */
    public void applyInternalCallback(Long paperId, PaperStructuredCardInternalRequest request) {
        if (request == null || request.status() == null || request.status().isBlank()) {
            throw new PaperStructuredCardInvalidStatusException("status is required");
        }
        switch (request.status()) {
            case "SUCCEEDED" -> applySucceeded(paperId, request);
            case "FAILED" -> applyFailed(paperId, request);
            default -> throw new PaperStructuredCardInvalidStatusException(
                    "status must be SUCCEEDED or FAILED");
        }
    }

    private void applySucceeded(Long paperId, PaperStructuredCardInternalRequest request) {
        if (request.fields() == null) {
            throw new PaperStructuredCardInvalidStatusException(
                    "fields are required when status is SUCCEEDED");
        }
        if (request.errorCode() != null || request.errorMessage() != null) {
            throw new PaperStructuredCardInvalidStatusException(
                    "error fields are only allowed when status is FAILED");
        }
        repository.upsertSucceeded(paperId, request.fields(), Instant.now());
    }

    private void applyFailed(Long paperId, PaperStructuredCardInternalRequest request) {
        if (request.errorCode() == null || request.errorCode().isBlank()) {
            throw new PaperStructuredCardInvalidStatusException(
                    "errorCode is required when status is FAILED");
        }
        if (!SUPPORTED_ERROR_CODES.contains(request.errorCode())) {
            throw new PaperStructuredCardInvalidStatusException(
                    "errorCode must be one of " + SUPPORTED_ERROR_CODES);
        }
        String errorMessage = request.errorMessage();
        if (errorMessage == null || errorMessage.isBlank()) {
            throw new PaperStructuredCardInvalidStatusException(
                    "errorMessage is required when status is FAILED");
        }
        if (errorMessage.length() > 1000) {
            throw new PaperStructuredCardInvalidStatusException(
                    "errorMessage must be 1000 characters or fewer");
        }
        repository.upsertFailed(paperId, request.errorCode(), errorMessage);
    }
}