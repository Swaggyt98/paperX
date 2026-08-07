package com.paperx.knowledgebase;

import java.util.Map;

import com.paperx.deletion.DeletionJob;

import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/knowledge-bases")
public class KnowledgeBaseController {
    private final KnowledgeBaseService knowledgeBaseService;
    private final KnowledgeBaseStatsService knowledgeBaseStatsService;

    public KnowledgeBaseController(
            KnowledgeBaseService knowledgeBaseService,
            KnowledgeBaseStatsService knowledgeBaseStatsService
    ) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.knowledgeBaseStatsService = knowledgeBaseStatsService;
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

    @GetMapping("/{id}/stats")
    KnowledgeBaseStatsResponse stats(
            @PathVariable("id") Long id,
            Authentication authentication
    ) {
        return knowledgeBaseStatsService.compute(authentication.getName(), id);
    }

    @DeleteMapping("/{id}")
    Map<String, Object> delete(@PathVariable Long id, Authentication authentication) {
        DeletionJob job = knowledgeBaseService.delete(authentication.getName(), id);
        return Map.of("deletionJobId", job.id(), "deleted", true);
    }
}