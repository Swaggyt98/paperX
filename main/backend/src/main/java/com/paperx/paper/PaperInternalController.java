package com.paperx.paper;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/internal/papers")
public class PaperInternalController {
    private static final Set<String> ERROR_CODES = Set.of(
            "EMB_DIMENSION_MISMATCH",
            "EMB_MODEL_FAILED",
            "EMB_MILVUS_FAILED",
            "EMB_SOURCE_NOT_FOUND"
    );
    private final PaperRepository paperRepository;

    public PaperInternalController(PaperRepository paperRepository) {
        this.paperRepository = paperRepository;
    }

    @GetMapping("/{paperId}/paragraphs")
    PaperEmbeddingSourceResponse paragraphs(@PathVariable Long paperId) {
        return paperRepository.findEmbeddingSourceByPaperId(paperId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paper not found."));
    }

    @PostMapping("/{paperId}/embedding-status")
    PaperEmbeddingStatusResponse updateStatus(
            @PathVariable Long paperId,
            @RequestBody PaperEmbeddingStatusRequest request
    ) {
        if (request.status() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Embedding status is required.");
        }
        validateStatusRequest(request);
        paperRepository.updateEmbeddingStatus(
                paperId,
                request.status(),
                request.embeddingVersion(),
                request.errorCode(),
                request.errorMessage()
        );
        return new PaperEmbeddingStatusResponse(true);
    }

    private void validateStatusRequest(PaperEmbeddingStatusRequest request) {
        boolean hasErrorCode = request.errorCode() != null && !request.errorCode().isBlank();
        boolean hasErrorMessage = request.errorMessage() != null && !request.errorMessage().isBlank();
        if (request.embeddingVersion() == null || request.embeddingVersion().isBlank()
                || request.embeddingVersion().length() > 255) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Embedding version is required and must be up to 255 characters."
            );
        }
        if (request.status() == PaperEmbeddingStatus.FAILED) {
            if (!hasErrorCode || !ERROR_CODES.contains(request.errorCode()) || !hasErrorMessage
                    || request.errorMessage().length() > 1000) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "FAILED status requires a supported error code and an error message up to 1000 characters."
                );
            }
            return;
        }
        if (hasErrorCode || hasErrorMessage) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Error fields are only allowed for FAILED status."
            );
        }
    }
}
