package com.paperx.paper;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/internal/paper-parse-tasks")
public class PaperParseCallbackController {
    private final PaperParseCallbackService paperParseCallbackService;

    public PaperParseCallbackController(PaperParseCallbackService paperParseCallbackService) {
        this.paperParseCallbackService = paperParseCallbackService;
    }

    @PostMapping("/{taskId}/callback")
    PaperParseCallbackResponse callback(
            @PathVariable Long taskId,
            @RequestBody PaperParseCallbackRequest request
    ) {
        paperParseCallbackService.applyResult(taskId, request);
        return new PaperParseCallbackResponse(true);
    }
}
