package com.paperx.deletion;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/internal/papers")
public class PaperDeleteCallbackController {

    private final DeletionService deletionService;

    @Autowired
    public PaperDeleteCallbackController(DeletionService deletionService) {
        this.deletionService = deletionService;
    }

    @DeleteMapping("/{paperId}/milvus-delete")
    public Map<String, Object> markMilvusDeleted(
            @PathVariable Long paperId,
            @RequestParam Long jobId) {
        deletionService.markMilvusDeleted(jobId, paperId);
        return Map.of("paperId", paperId, "jobId", jobId, "status", "marked");
    }
}
