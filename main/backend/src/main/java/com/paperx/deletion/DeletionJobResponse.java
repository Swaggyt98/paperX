package com.paperx.deletion;

import java.time.Instant;
import java.util.List;

public record DeletionJobResponse(
        Long id,
        String targetType,
        Long targetId,
        String status,
        Long requestedBy,
        Instant startedAt,
        Instant finishedAt,
        List<DeletionCheck> checks
) {}
