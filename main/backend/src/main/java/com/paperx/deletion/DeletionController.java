package com.paperx.deletion;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;

import java.util.List;

@RestController
@RequestMapping("/api/v1/deletion-jobs")
public class DeletionController {

    private final DeletionRepository repository;
    private final DeletionService service;

    @Autowired
    public DeletionController(DeletionRepository repository, DeletionService service) {
        this.repository = repository;
        this.service = service;
    }

    @GetMapping("/{jobId}")
    public DeletionJobResponse get(@PathVariable Long jobId, Authentication authentication) {
        DeletionJob job = service.findOwnedJob(authentication.getName(), jobId);
        List<DeletionCheck> checks = repository.findChecksByJobId(jobId);
        return new DeletionJobResponse(
                job.id(),
                job.targetType(),
                job.targetId(),
                job.status(),
                job.requestedBy(),
                job.startedAt(),
                job.finishedAt(),
                checks
        );
    }
}
