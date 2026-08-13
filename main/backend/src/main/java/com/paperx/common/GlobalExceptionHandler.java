package com.paperx.common;

import com.paperx.auth.InvalidCredentialsException;
import com.paperx.auth.AuthTokenInvalidException;
import com.paperx.admin.AdminForbiddenException;
import com.paperx.admin.AdminRoleInvalidException;
import com.paperx.citation.CitationForbiddenException;
import com.paperx.citation.CitationNotFoundException;
import com.paperx.knowledgebase.KnowledgeBaseForbiddenException;
import com.paperx.paper.PaperCopyrightRequiredException;
import com.paperx.paper.PaperForbiddenException;
import com.paperx.paper.PaperStructuredCardInvalidStatusException;
import com.paperx.paper.PaperDuplicateException;
import com.paperx.paper.PaperPageRenderer;
import com.paperx.paper.PaperRangeNotSatisfiableException;
import com.paperx.paper.PaperTooLargeException;
import com.paperx.paper.PaperTypeInvalidException;
import com.paperx.qa.QaAccessDeniedException;
import com.paperx.qa.QaModelFailedException;
import com.paperx.qa.QaResponseInvalidException;
import com.paperx.qa.QaSessionNotFoundException;
import com.paperx.deletion.DeletionForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(PaperRangeNotSatisfiableException.class)
    ResponseEntity<Void> handleRangeNotSatisfiable(PaperRangeNotSatisfiableException ex) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        headers.set(HttpHeaders.CONTENT_RANGE, "bytes */%d".formatted(ex.fileSize()));
        return new ResponseEntity<>(headers, HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<ApiError> handleInvalidCredentials() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiError("AUTH_INVALID_CREDENTIALS", "Invalid username or password."));
    }

    @ExceptionHandler(AuthTokenInvalidException.class)
    ResponseEntity<ApiError> handleInvalidToken() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiError("AUTH_TOKEN_INVALID", "Authentication token is invalid."));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> handleValidationError() {
        return ResponseEntity.badRequest()
                .body(new ApiError("REQUEST_INVALID", "Request body is invalid."));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> handleUnreadableRequest() {
        return ResponseEntity.badRequest()
                .body(new ApiError("REQUEST_INVALID", "Request body is invalid."));
    }

    @ExceptionHandler(PaperPageRenderer.PaperNotRenderableException.class)
    ResponseEntity<ApiError> handleNotRenderable() {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(new ApiError("PAPER_NOT_RENDERABLE", "Paper cannot be rendered"));
    }

    @ExceptionHandler(PaperPageRenderer.PaperPageNotFoundException.class)
    ResponseEntity<ApiError> handlePageNotFound(PaperPageRenderer.PaperPageNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("PAPER_PAGE_NOT_FOUND", ex.getMessage()));
    }

    @ExceptionHandler(PaperPageRenderer.PaperRenderFailedException.class)
    ResponseEntity<ApiError> handleRenderFailed() {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ApiError("PAPER_RENDER_FAILED", "PDF render failed"));
    }

    @ExceptionHandler(PaperPageRenderer.PaperRenderInvalidWidthException.class)
    ResponseEntity<ApiError> handleInvalidWidth(PaperPageRenderer.PaperRenderInvalidWidthException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiError("PAPER_RENDER_INVALID_WIDTH", ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest()
                .body(new ApiError("REQUEST_INVALID", ex.getMessage() != null ? ex.getMessage() : "Invalid argument."));
    }
    @ExceptionHandler(AdminForbiddenException.class)
    ResponseEntity<ApiError> handleAdminForbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("ADMIN_FORBIDDEN", "Admin operation forbidden."));
    }

    @ExceptionHandler(AdminRoleInvalidException.class)
    ResponseEntity<ApiError> handleAdminRoleInvalid() {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiError("ADMIN_ROLE_INVALID", "Unknown role code supplied."));
    }

    @ExceptionHandler(com.paperx.paper.PaperPermissionDeniedException.class)
    ResponseEntity<ApiError> handlePaperPermissionDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("PAPER_PERMISSION_DENIED", "User is not allowed to upload papers."));
    }

    @ExceptionHandler(PaperForbiddenException.class)
    ResponseEntity<ApiError> handlePaperForbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("PAPER_FORBIDDEN", "Paper does not belong to the current user."));
    }

    @ExceptionHandler(DeletionForbiddenException.class)
    ResponseEntity<ApiError> handleDeletionForbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("DELETION_FORBIDDEN", "Deletion job does not belong to the current user."));
    }
    @ExceptionHandler(PaperCopyrightRequiredException.class)
    ResponseEntity<ApiError> handleCopyrightRequired() {
        return ResponseEntity.badRequest()
                .body(new ApiError("PAPER_COPYRIGHT_REQUIRED", "Copyright confirmation is required."));
    }

    @ExceptionHandler(PaperTypeInvalidException.class)
    ResponseEntity<ApiError> handlePaperTypeInvalid() {
        return ResponseEntity.badRequest()
                .body(new ApiError("PAPER_TYPE_INVALID", "Only PDF files are supported."));
    }

    @ExceptionHandler(PaperTooLargeException.class)
    ResponseEntity<ApiError> handlePaperTooLarge() {
        return ResponseEntity.badRequest()
                .body(new ApiError("PAPER_TOO_LARGE", "PDF is too large. Max 200 MB per file."));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiError> handleMaxUploadSizeExceeded() {
        return ResponseEntity.badRequest()
                .body(new ApiError("PAPER_TOO_LARGE", "PDF file is too large."));
    }

    @ExceptionHandler(PaperDuplicateException.class)
    ResponseEntity<Map<String, Object>> handlePaperDuplicate(PaperDuplicateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new PaperDuplicateError(
                        "PAPER_DUPLICATE",
                        "A paper with the same SHA-256 already exists in this knowledge base.",
                        ex.paperId(),
                        ex.parseTaskId(),
                        ex.paperStatus()
                ).toBody());
    }

    @ExceptionHandler(KnowledgeBaseForbiddenException.class)
    ResponseEntity<ApiError> handleKnowledgeBaseForbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("KB_FORBIDDEN", "Knowledge base does not belong to the current user."));
    }

    @ExceptionHandler(QaSessionNotFoundException.class)
    ResponseEntity<ApiError> handleQaSessionNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("QA_SESSION_NOT_FOUND", "QA session was not found."));
    }

    @ExceptionHandler(QaAccessDeniedException.class)
    ResponseEntity<ApiError> handleQaAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("QA_FORBIDDEN", "QA session does not belong to the current user."));
    }

    @ExceptionHandler(QaModelFailedException.class)
    ResponseEntity<ApiError> handleQaModelFailed() {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ApiError("QA_MODEL_FAILED", "The AI model could not complete the answer."));
    }

    @ExceptionHandler(QaResponseInvalidException.class)
    ResponseEntity<ApiError> handleQaResponseInvalid() {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ApiError("QA_RESPONSE_INVALID", "The AI response did not satisfy the citation contract."));
    }

    @ExceptionHandler(CitationNotFoundException.class)
    ResponseEntity<ApiError> handleCitationNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("CITE_NOT_FOUND", "Citation was not found."));
    }


    @ExceptionHandler(PaperStructuredCardInvalidStatusException.class)
    ResponseEntity<ApiError> handleCardInvalidStatus(PaperStructuredCardInvalidStatusException ex) {
        return ResponseEntity.badRequest()
                .body(new ApiError("CARD_INVALID_REQUEST", ex.getMessage()));
    }

    @ExceptionHandler(CitationForbiddenException.class)
    ResponseEntity<ApiError> handleCitationForbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("CITE_FORBIDDEN", "Citation does not belong to the current user."));
    }
}
