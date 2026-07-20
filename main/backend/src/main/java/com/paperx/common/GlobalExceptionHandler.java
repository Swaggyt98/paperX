package com.paperx.common;

import com.paperx.auth.InvalidCredentialsException;
import com.paperx.auth.AuthTokenInvalidException;
import com.paperx.knowledgebase.KnowledgeBaseForbiddenException;
import com.paperx.paper.PaperCopyrightRequiredException;
import com.paperx.paper.PaperTooLargeException;
import com.paperx.paper.PaperTypeInvalidException;
import com.paperx.qa.QaAccessDeniedException;
import com.paperx.qa.QaSessionNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {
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
                .body(new ApiError("PAPER_TOO_LARGE", "PDF file is too large."));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiError> handleMaxUploadSizeExceeded() {
        return ResponseEntity.badRequest()
                .body(new ApiError("PAPER_TOO_LARGE", "PDF file is too large."));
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
}
