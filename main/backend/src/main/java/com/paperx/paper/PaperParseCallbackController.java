package com.paperx.paper;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal endpoint that lets the AI worker (Docling main path + PyMuPDF /
 * pdfplumber fallbacks) report the outcome of a paper-parse task back to
 * Java.
 *
 * <p>Two routes coexist on purpose:
 * <ul>
 *   <li>{@code /callback} (v1) — legacy envelope that carries just pages,
 *       paragraphs and parse status. SUCCEEDED on this route drives the
 *       legacy mark-succeeded + embedding-publish path; FAILED callbacks
 *       still travel over v1.</li>
 *   <li>{@code /callback/v2} — Spec section 7.1 artefact envelope. Only
 *       SUCCEEDED callbacks travel over this route; the controller hands the
 *       DTO to {@link PaperService#handleParseSuccess} which persists
 *       figures / tables / formulas, stamps the parser on existing
 *       paragraphs and updates {@code papers.file_etag} for idempotency.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/internal/paper-parse-tasks")
public class PaperParseCallbackController {
    private final PaperParseCallbackService paperParseCallbackService;
    private final PaperService paperService;

    public PaperParseCallbackController(
            PaperParseCallbackService paperParseCallbackService,
            PaperService paperService
    ) {
        this.paperParseCallbackService = paperParseCallbackService;
        this.paperService = paperService;
    }

    @PostMapping("/{taskId}/callback")
    PaperParseCallbackResponse callback(
            @PathVariable Long taskId,
            @RequestBody PaperParseCallbackRequest request
    ) {
        paperParseCallbackService.applyResult(taskId, request);
        return new PaperParseCallbackResponse(true);
    }

    /**
     * V2 callback route. Accepts the full Docling-extracted artefact payload
     * (figures / tables / formulas / parser provenance) and forwards it to
     * the service-layer handler that writes the artefacts and stamps the
     * parser on existing paragraphs.
     */
    @PostMapping("/{taskId}/callback/v2")
    PaperParseCallbackResponse callbackV2(
            @PathVariable Long taskId,
            @RequestBody PaperParseCallbackDtos.PaperParseResultDto dto
    ) {
        paperService.handleParseSuccess(taskId, dto);
        return new PaperParseCallbackResponse(true);
    }
}