package com.paperx.deletion;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/deletion-jobs")
public class DeletionController {

    private final DeletionRepository repository;

    @Autowired
    public DeletionController(DeletionRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/{jobId}")
    public DeletionJobResponse get(@PathVariable Long jobId) {
        DeletionJob job = repository.findJobById(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Deletion job not found."));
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
