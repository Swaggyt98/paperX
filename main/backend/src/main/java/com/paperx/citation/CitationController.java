package com.paperx.citation;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/citations")
public class CitationController {
    private final CitationService service;

    public CitationController(CitationService service) {
        this.service = service;
    }

    @GetMapping("/{citationId}")
    CitationResponse get(@PathVariable Long citationId, Authentication authentication) {
        return service.get(authentication.getName(), citationId);
    }
}
