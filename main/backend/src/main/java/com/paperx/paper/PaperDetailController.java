package com.paperx.paper;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/papers")
public class PaperDetailController {
    private final PaperService paperService;

    public PaperDetailController(PaperService paperService) {
        this.paperService = paperService;
    }

    @GetMapping("/{paperId}")
    PaperDetailResponse detail(@PathVariable Long paperId, Authentication authentication) {
        return paperService.detail(paperId, authentication.getName());
    }
}
