package com.paperx.deletion;

import java.time.Instant;

public record DeletionCheck(
        Long id,
        Long jobId,
        String component,
        String targetKey,
        boolean deleted,
        Instant checkedAt,
        String errorMessage
) {}
