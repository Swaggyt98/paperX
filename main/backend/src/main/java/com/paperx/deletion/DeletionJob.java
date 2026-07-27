package com.paperx.deletion;

import java.time.Instant;

public record DeletionJob(
        Long id,
        String targetType,
        Long targetId,
        String status,
        Long requestedBy,
        Instant startedAt,
        Instant finishedAt
) {}
