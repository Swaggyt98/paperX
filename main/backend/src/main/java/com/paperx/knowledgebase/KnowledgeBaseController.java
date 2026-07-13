package com.paperx.knowledgebase;

import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/knowledge-bases")
public class KnowledgeBaseController {
    private final KnowledgeBaseService knowledgeBaseService;

    public KnowledgeBaseController(KnowledgeBaseService knowledgeBaseService) {
        this.knowledgeBaseService = knowledgeBaseService;
    }

    @PostMapping
    KnowledgeBaseCreateResponse create(
            @Valid @RequestBody CreateKnowledgeBaseRequest request,
            Authentication authentication
    ) {
        return knowledgeBaseService.create(authentication.getName(), request);
    }

    @GetMapping
    KnowledgeBaseListResponse list(Authentication authentication) {
        return knowledgeBaseService.list(authentication.getName());
    }
}
