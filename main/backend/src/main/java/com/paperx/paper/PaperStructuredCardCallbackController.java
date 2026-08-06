package com.paperx.paper;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal endpoint the AI service calls once it finishes a card
 * generation pass. Auth is the shared internal token enforced by
 * {@link com.paperx.config.SecurityConfig}; there is no per-user check
 * because the AI acts on behalf of the system.
 */
@RestController
@RequestMapping("/api/v1/internal/papers")
public class PaperStructuredCardCallbackController {

    private final PaperStructuredCardService cardService;

    public PaperStructuredCardCallbackController(PaperStructuredCardService cardService) {
        this.cardService = cardService;
    }

    @PostMapping("/{paperId}/structured-card")
    PaperStructuredCardInternalResponse callback(
            @PathVariable Long paperId,
            @RequestBody PaperStructuredCardInternalRequest request
    ) {
        cardService.applyInternalCallback(paperId, request);
        return new PaperStructuredCardInternalResponse(true);
    }
}